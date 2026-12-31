package liquibase.integration.commandline

import java.sql.DriverManager
import java.util.regex.Pattern
import liquibase.CatalogAndSchema
import liquibase.GlobalConfiguration
import liquibase.Scope
import liquibase.changelog.visitor.DefaultChangeExecListener
import liquibase.database.core.H2Database
import liquibase.database.jvm.JdbcConnection
import liquibase.diff.output.DiffOutputControl
import liquibase.exception.DatabaseException
import liquibase.executor.ExecutorService
import liquibase.resource.ClassLoaderResourceAccessor
import liquibase.statement.core.RawSqlStatement
import spock.lang.Specification
import spock.lang.Unroll

class CommandLineBehaviorTest extends Specification {

    // ---- merged from CommandLineUtilsBugFixRegressionTest.groovy ----


    def "generate changelog accepts a null schema array"() {
        given:
        def connection = DriverManager.getConnection("jdbc:h2:mem:cli_null_schemas;DB_CLOSE_DELAY=0")
        def database = new H2Database()
        database.setConnection(new JdbcConnection(connection))
        def executor = Scope.getCurrentScope().getSingleton(ExecutorService).getExecutor("jdbc", database)
        executor.execute(new RawSqlStatement("CREATE TABLE cli_table (id INT)"))
        def output = File.createTempFile("cli-null-schemas", ".xml")
        output.delete()

        when:
        CommandLineUtils.doGenerateChangeLog(output.absolutePath, database, null as CatalogAndSchema[],
                null, "author", null, null, new DiffOutputControl(), false,
                null, null)

        then:
        output.exists()
        output.text.toLowerCase().contains("cli_table")

        cleanup:
        output.delete()
        connection.close()
    }

    // ---- merged from CommandLineBusinessRequirementsTest.groovy ----


    def "missing listener class returns null"() {
        expect:
        ChangeExecListenerUtils.getChangeExecListener(new H2Database(), new ClassLoaderResourceAccessor(), null, null) == null
    }

    def "default listener class is instantiated"() {
        when:
        def listener = ChangeExecListenerUtils.getChangeExecListener(
                new H2Database(), new ClassLoaderResourceAccessor(),
                ChangeExecListenerNoPropertiesOrDatabase.class.name, null)

        then:
        listener instanceof ChangeExecListenerNoPropertiesOrDatabase
    }

    def "missing listener properties file is reported"() {
        when:
        ChangeExecListenerUtils.getChangeExecListener(
                new H2Database(), new ClassLoaderResourceAccessor(),
                ChangeExecListenerNoPropertiesOrDatabase.class.name, "/does/not/exist/listener.properties")

        then:
        thrown(FileNotFoundException)
    }

    def "banner honors the banner configuration and includes version metadata"() {
        when: "a fresh banner is rendered with the setting enabled and disabled"
        def withBanner = Scope.child([(GlobalConfiguration.SHOW_BANNER.key): true], {
            return new Banner().toString()
        } as Scope.ScopedRunnerWithReturn<String>)
        def withoutBanner = Scope.child([(GlobalConfiguration.SHOW_BANNER.key): false], {
            return new Banner().toString()
        } as Scope.ScopedRunnerWithReturn<String>)

        then: "the banner art is printed only when the setting is enabled"
        withBanner.contains("##")
        !withoutBanner.contains("##")

        and: "the startup line follows the localized resource bundle in any JVM locale"
        def startupMessage = ResourceBundle.getBundle("liquibase/i18n/liquibase-core").getString("starting.liquibase.at.timestamp")
        def startupRegex = startupMessage.split(/%(\d+\$)?s/).collect { Pattern.quote(it) }.join("(?s).*")
        withoutBanner.matches("(?s).*" + startupRegex + ".*")

        and: "version metadata is rendered"
        withBanner.contains("Liquibase")
    }

    // ---- merged from CommandLineUtilsCoverageTest.groovy ----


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
