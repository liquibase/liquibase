package liquibase.command.core.helpers

import java.lang.reflect.Method
import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Scope
import liquibase.changelog.ChangeLogHistoryServiceFactory
import liquibase.changelog.ChangeLogParameters
import liquibase.changelog.StandardChangeLogHistoryService
import liquibase.command.CommandResultsBuilder
import liquibase.command.CommandScope
import liquibase.database.Database
import liquibase.database.DatabaseConnection
import liquibase.database.core.MockDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.license.LicenseTrackingArgs
import spock.lang.Specification

class CommandHelpersBehaviorTest extends Specification {

    // ---- merged from CommandHelperBugFixRegressionTest.groovy ----


    def "license usage logging tolerates a database without a connection"() {
        given:
        def database = new MockDatabase() {
            @Override
            DatabaseConnection getConnection() {
                return null
            }
        }
        def step = new DbUrlConnectionCommandStep()

        when:
        Scope.child([(LicenseTrackingArgs.ENABLED.getKey()): true,
                     (Scope.Attr.licenseTrackList.name()): new liquibase.license.LicenseTrackList()], {
            step.logLicenseUsage(null, database, true, false)
        } as Scope.ScopedRunner)

        then:
        noExceptionThrown()
    }

    // ---- merged from CommandBugFixRegressionTest.groovy ----


    def "removeQueryParameters is null-safe"() {
        expect:
        DbUrlConnectionCommandStep.removeQueryParameters(null) == null
        DbUrlConnectionCommandStep.removeQueryParameters("jdbc:h2:mem:test?x=1") == "jdbc:h2:mem:test"
    }

    def "provided database without a connection does not NPE while logging the url"() {
        given:
        def database = new MockDatabase() {
            @Override
            liquibase.database.DatabaseConnection getConnection() {
                return null
            }
        }
        def scope = new CommandScope("update")
        scope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.DATABASE_ARG, database)

        when:
        def result = new DbUrlConnectionCommandStep().obtainDatabase(scope)

        then:
        result == database
    }

    // ---- merged from CommandHelperCoverageTest.groovy ----


    def "helper dependencies and command names are declared"() {
        expect:
        new DatabaseChangelogCommandStep().requiredDependencies().contains(liquibase.database.Database)
        new DatabaseChangelogCommandStep().providedDependencies().contains(liquibase.changelog.DatabaseChangeLog)
        new DatabaseChangelogCommandStep().defineCommandNames()[0][0] == "changelogCommandStep"
        new DbUrlConnectionCommandStep().requiredDependencies().contains(DbUrlConnectionArgumentsCommandStep)
        new PreCompareCommandStep().providedDependencies().contains(liquibase.diff.compare.CompareControl)
        new LockServiceCommandStep().providedDependencies().contains(liquibase.lockservice.LockService)
        new OutputWriterCommandStep().defineCommandNames() != null
    }

    def "helper steps are internal"() {
        expect:
        new DatabaseChangelogCommandStep().internal
        new DbUrlConnectionCommandStep().internal
        new LockServiceCommandStep().internal
        new ShowSummaryArgument().internal
    }

    def "mdc filters tolerate null context and label expressions"() {
        when:
        DatabaseChangelogCommandStep.addCommandFiltersMdc(null, null)

        then:
        noExceptionThrown()
    }

    def "mdc filters stringify context and label expressions"() {
        when:
        DatabaseChangelogCommandStep.addCommandFiltersMdc(new LabelExpression("l"), new Contexts("c"))

        then:
        noExceptionThrown()
    }

    def "lock cleanup without a held lock is a no-op"() {
        given:
        def scope = new liquibase.command.CommandScope("update")
        scope.provideDependency(liquibase.database.Database.class, new MockDatabase())
        def results = new CommandResultsBuilder(scope, new ByteArrayOutputStream())

        when:
        new LockServiceCommandStep().cleanUp(results)

        then:
        noExceptionThrown()
    }
}
