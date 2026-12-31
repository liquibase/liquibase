package liquibase.changelog

import liquibase.Scope
import liquibase.change.core.RawSQLChange
import liquibase.database.DatabaseConnection
import liquibase.database.core.PostgresDatabase
import liquibase.executor.Executor
import liquibase.executor.ExecutorService
import liquibase.executor.LoggingExecutor
import spock.lang.Specification

class ChangeSetPostgresRollbackTest extends Specification {

    def "rollback initializes PostgreSQL schema before SQL with runInTransaction=#runInTransaction and deferCommit=#deferCommit"() {
        given:
        def autoCommit = false
        def connection = Mock(DatabaseConnection) {
            getAutoCommit() >> { autoCommit }
            setAutoCommit(_) >> { boolean value -> autoCommit = value }
            nativeSQL(_) >> { String sql -> sql }
        }
        def database = new PostgresDatabase()
        database.connection = connection
        database.defaultSchemaName = "target"
        def executor = Mock(Executor) {
            updatesDatabase() >> true
        }
        def executorService = Scope.currentScope.getSingleton(ExecutorService)
        executorService.setExecutor("jdbc", database, executor)
        def changeSet = new ChangeSet("1", "test", false, false, "rollback.sql", null, null,
                runInTransaction, new DatabaseChangeLog())
        changeSet.rollback.changes.add(new RawSQLChange("DELETE FROM sql_tbl"))
        def setCommand = runInTransaction ? "SET LOCAL SEARCH_PATH" : "SET SEARCH_PATH"

        when:
        changeSet.rollback(database, null, deferCommit)

        then:
        1 * executor.queryForObject({ it.sql == "SHOW SEARCH_PATH" }, String) >> "public"

        then:
        1 * executor.execute({ it.sql == "${setCommand} TO target, \"public\"" })

        then:
        1 * executor.execute({ it.sql == "DELETE FROM sql_tbl" }, _)

        then:
        (runInTransaction && !deferCommit ? 1 : 0) * connection.commit()
        (!runInTransaction ? 1 : 0) * executor.execute({ it.sql == 'SET SEARCH_PATH TO "public"' })

        cleanup:
        executorService.clearExecutor("jdbc", database)

        where:
        [runInTransaction, deferCommit] << [[false, true], [false, true]].combinations()
    }

    def "rollback SQL does not initialize PostgreSQL schema with a LoggingExecutor"() {
        given:
        def database = new PostgresDatabase()
        database.connection = Stub(DatabaseConnection) {
            nativeSQL(_) >> { String sql -> sql }
        }
        database.defaultSchemaName = "target"
        def readExecutor = Mock(Executor)
        def output = new StringWriter()
        def executor = new LoggingExecutor(readExecutor, output, database)
        def executorService = Scope.currentScope.getSingleton(ExecutorService)
        executorService.setExecutor("jdbc", database, executor)
        def changeSet = new ChangeSet("1", "test", false, false, "rollback.sql", null, null,
                true, new DatabaseChangeLog())
        changeSet.rollback.changes.add(new RawSQLChange("DELETE FROM sql_tbl"))

        when:
        changeSet.rollback(database)

        then:
        0 * readExecutor._
        output.toString().contains("DELETE FROM sql_tbl;")
        !output.toString().contains("SEARCH_PATH")

        cleanup:
        executorService.clearExecutor("jdbc", database)
    }
}