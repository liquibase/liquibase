package liquibase.integration.commandline

import liquibase.CatalogAndSchema
import liquibase.Scope
import liquibase.database.core.H2Database
import liquibase.diff.output.DiffOutputControl
import liquibase.exception.DatabaseException
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification
import spock.lang.Unroll

class CommandLineUtilsCoverageTest extends Specification {

    def "createDatabaseObject opens an H2 database and applies table name defaults"() {
        when:
        def database = CommandLineUtils.createDatabaseObject(
                new ClassLoaderResourceAccessor(),
                "jdbc:h2:mem:cli_cov_${UUID.randomUUID()};DB_CLOSE_DELAY=0",
                "sa", "", null, null, null, false, false, null, null, null,
                null, null, "CHANGELOG", null)

        then:
        database instanceof H2Database
        database.databaseChangeLogTableName == "CHANGELOG"
        database.databaseChangeLogLockTableName == "CHANGELOGLOCK"

        cleanup:
        database?.close()
    }

    def "createDatabaseObject applies explicit table names and default schema"() {
        when:
        def database = CommandLineUtils.createDatabaseObject(
                new ClassLoaderResourceAccessor(),
                "jdbc:h2:mem:cli_cov_${UUID.randomUUID()};DB_CLOSE_DELAY=0",
                "sa", "", null, "CAT", "PUBLIC", false, true, null, null, null,
                null, null, "CHANGELOG", "CHANGELOGLOCK")

        then:
        database.databaseChangeLogTableName == "CHANGELOG"
        database.databaseChangeLogLockTableName == "CHANGELOGLOCK"
        database.outputDefaultSchema

        cleanup:
        database?.close()
    }

    def "createDatabaseObject wraps invalid URLs in a DatabaseException"() {
        when:
        CommandLineUtils.createDatabaseObject(
                new ClassLoaderResourceAccessor(),
                "jdbc:unknown:mem:cli", "sa", "", null, null, null, false, false,
                null, null, null, null, null, null, null)

        then:
        thrown(DatabaseException)
    }

    def "generate changelog accepts an explicit schema array"() {
        given:
        def database = CommandLineUtils.createDatabaseObject(
                new ClassLoaderResourceAccessor(),
                "jdbc:h2:mem:cli_cov_${UUID.randomUUID()};DB_CLOSE_DELAY=0",
                "sa", "", null, null, null, false, false, null, null, null,
                null, null, null, null)
        def executor = Scope.getCurrentScope().getSingleton(liquibase.executor.ExecutorService)
                .getExecutor("jdbc", database)
        executor.execute(new liquibase.statement.core.RawSqlStatement("CREATE TABLE covered_table (id INT)"))
        def output = File.createTempFile("cli-covered", ".xml")
        output.delete()

        when:
        CommandLineUtils.doGenerateChangeLog(output.absolutePath, database,
                [new CatalogAndSchema(null, null)] as CatalogAndSchema[], null, "author", null, null,
                new DiffOutputControl(), false, null, null)

        then:
        output.exists()
        output.text.toLowerCase().contains("covered_table")

        cleanup:
        output?.delete()
        database?.close()
    }
}
