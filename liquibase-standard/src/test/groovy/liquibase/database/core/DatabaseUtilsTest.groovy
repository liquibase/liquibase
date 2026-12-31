package liquibase.database.core

import liquibase.Scope
import liquibase.database.DatabaseConnection
import liquibase.database.ObjectQuotingStrategy
import liquibase.executor.Executor
import liquibase.executor.ExecutorService
import liquibase.precondition.core.SqlPrecondition
import spock.lang.Specification

class DatabaseUtilsTest extends Specification {

    def "PostgreSQL #operation initializes the schema when search path matches the catalog with autoCommit=#autoCommit"() {
        given:
        def database = new PostgresDatabase()
        database.connection = Stub(DatabaseConnection) {
            getAutoCommit() >> autoCommit
            getCatalog() >> "app"
        }
        database.defaultSchemaName = "target"
        def executor = Mock(Executor) {
            updatesDatabase() >> true
        }
        def executorService = Scope.currentScope.getSingleton(ExecutorService)
        executorService.setExecutor("jdbc", database, executor)
        def setCommand = autoCommit ? "SET SEARCH_PATH" : "SET LOCAL SEARCH_PATH"

        when:
        if (operation == "initialize") {
            DatabaseUtils.initializeDatabase(database.defaultCatalogName, database.defaultSchemaName, database)
        } else {
            new SqlPrecondition(sql: "select count(*) from test", expectedResult: "1").check(database, null, null, null)
        }

        then:
        1 * executor.queryForObject({ it.sql == "SHOW SEARCH_PATH" }, String) >> "app"

        then:
        1 * executor.execute({ it.sql == "${setCommand} TO target, \"app\"" })

        then:
        (operation == "precondition" ? 1 : 0) * executor.queryForObject({ it.sql == "select count(*) from test" }, String) >> "1"

        cleanup:
        executorService.clearExecutor("jdbc", database)

        where:
        [operation, autoCommit] << [["initialize", "precondition"], [false, true]].combinations()
    }

    def "PostgreSQL skips initialization when search path already starts with the schema: #searchPath"() {
        given:
        def database = new PostgresDatabase()
        def executor = Mock(Executor)
        def executorService = Scope.currentScope.getSingleton(ExecutorService)
        executorService.setExecutor("jdbc", database, executor)

        when:
        DatabaseUtils.initializeDatabase("app", "target", database)

        then:
        1 * executor.queryForObject({ it.sql == "SHOW SEARCH_PATH" }, String) >> searchPath
        0 * executor._

        cleanup:
        executorService.clearExecutor("jdbc", database)

        where:
        searchPath << ["target", '"target"', "target, public", '"target", public']
    }

    def "PostgreSQL #operation quotes schema #schemaName exactly once with preserveCase=#preserveCase and autoCommit=#autoCommit"() {
        given:
        def database = new PostgresDatabase()
        database.objectQuotingStrategy = ObjectQuotingStrategy.LEGACY
        database.connection = Stub(DatabaseConnection) {
            getAutoCommit() >> autoCommit
        }
        def executor = Mock(Executor)
        def executorService = Scope.currentScope.getSingleton(ExecutorService)
        executorService.setExecutor("jdbc", database, executor)
        def setCommand = autoCommit ? "SET SEARCH_PATH" : "SET LOCAL SEARCH_PATH"

        when:
        Scope.child(["liquibase.preserveSchemaCase": preserveCase], {
            database.defaultSchemaName = schemaName
            switch (operation) {
                case "initialize":
                    DatabaseUtils.initializeDatabase(null, schemaName, database)
                    break
                case "precondition":
                    new SqlPrecondition(sql: "select 1", expectedResult: "1").check(database, null, null, null)
                    break
                case "rollback":
                    database.rollback()
                    break
            }
        } as Scope.ScopedRunner)

        then:
        executor.updatesDatabase() >> true
        1 * executor.queryForObject({ it.sql == "SHOW SEARCH_PATH" }, String) >> "public"
        1 * executor.execute({ it.sql == "${setCommand} TO ${expectedSchema}, \"public\"" })
        (operation == "precondition" ? 1 : 0) * executor.queryForObject({ it.sql == "select 1" }, String) >> "1"

        cleanup:
        executorService.clearExecutor("jdbc", database)

        where:
        [operation, autoCommit, schemaCase] << [
                ["initialize", "precondition", "rollback"],
                [false, true],
                [
                        ["precheck_schema", false, "precheck_schema"],
                        ["precheck_schema", true, '"precheck_schema"'],
                        ["PrecheckSchema", false, '"PrecheckSchema"'],
                        ["PrecheckSchema", true, '"PrecheckSchema"'],
                        ["precheck@schema", false, '"precheck@schema"'],
                        ["precheck-schema", false, '"precheck-schema"'],
                        ['precheck"schema', false, '"precheck""schema"'],
                        ['Precheck"schema', false, '"Precheck""schema"'],
                        ['Precheck"schema', true, '"Precheck""schema"']
                ]
        ].combinations()
        schemaName = schemaCase[0]
        preserveCase = schemaCase[1]
        expectedSchema = schemaCase[2]
    }
}