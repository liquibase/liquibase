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

    // ---- merged from DatabaseChangelogCommandStepTest.groovy ----


    def "cleanUp only resets the ChangeLogHistoryService for its own database"() {
        // Cross-module state corruption in parallel (-T) Maven reactor builds, bug 3 of 3: this helper
        // step's cleanUp() used to call the blanket ChangeLogHistoryServiceFactory.resetAll(),
        // which - since the factory is a single JVM-wide singleton since #7877 - discarded every
        // other concurrently-running Maven module's cached ChangeLogHistoryService too, not just
        // the finishing module's own. A module hit by that wipe fell back to
        // StandardChangeLogHistoryService (supports() always true) instead of its own offline-aware
        // service, producing a raw ClassCastException. This only misfired in roughly 1 run in 15
        // under a real -T Maven build - too rare for a threaded/looping test - so this exercises
        // cleanUp() directly for two "modules" sharing the same JVM-wide factory instance.
        given: "two independent executions (as concurrently-running Maven modules would each have) with their own cached ChangeLogHistoryService"
        def factory = Scope.getCurrentScope().getSingleton(ChangeLogHistoryServiceFactory.class)
        factory.resetAll()
        def databaseA = new MockDatabase()
        def databaseB = new MockDatabase()
        def resets = [:].withDefault { 0 }
        def serviceA = new StandardChangeLogHistoryService() {
            @Override void reset() { resets["A"]++; super.reset() }
        }
        serviceA.setDatabase(databaseA)
        def serviceB = new StandardChangeLogHistoryService() {
            @Override void reset() { resets["B"]++; super.reset() }
        }
        serviceB.setDatabase(databaseB)
        factory.registerForDatabase(databaseA, serviceA)
        factory.registerForDatabase(databaseB, serviceB)

        def step = new DatabaseChangelogCommandStep()
        def commandA = new CommandScope(DatabaseChangelogCommandStep.COMMAND_NAME)
                .provideDependency(Database.class, databaseA)
        def resultsBuilderA = new CommandResultsBuilder(commandA, new ByteArrayOutputStream())

        when: "module A finishes and cleans up while module B is still in flight"
        step.cleanUp(resultsBuilderA)

        then: "module A's own service was invalidated and module B's was left alone"
        resets["A"] == 1
        resets["B"] == 0

        and: "both modules keep their own service for any subsequent command"
        factory.getChangeLogService(databaseA).is(serviceA)
        factory.getChangeLogService(databaseB).is(serviceB)

        cleanup:
        factory.resetAll()
    }

    private ChangeLogParameters parametersFor(CommandScope scope, Database database) {
        Method method = DatabaseChangelogCommandStep.getDeclaredMethod(
            "getChangeLogParameters", CommandScope, liquibase.database.Database)
        method.setAccessible(true)
        return (ChangeLogParameters) method.invoke(new DatabaseChangelogCommandStep(), scope, database)
    }

    def "command contexts and labels take precedence over changelog parameter defaults"() {
        given:
        def database = new MockDatabase()
        def scope = new CommandScope("update")
        scope.addArgumentValue(DatabaseChangelogCommandStep.CONTEXTS_ARG, "prod")
        scope.addArgumentValue(DatabaseChangelogCommandStep.LABEL_FILTER_ARG, "release")

        when:
        def parameters = parametersFor(scope, database)

        then:
        parameters.getContexts().toString() == "prod"
        parameters.getLabels().getOriginalString() == "release"
        scope.getDependency(Contexts.class).toString() == "prod"
        scope.getDependency(LabelExpression.class).getOriginalString() == "release"

        cleanup:
        database.close()
    }

    def "empty command filters preserve configured changelog parameters"() {
        given:
        def database = new MockDatabase()
        def scope = new CommandScope("update")
        def configured = new ChangeLogParameters(database)
        configured.setContexts(new Contexts("test"))
        configured.setLabels(new LabelExpression("unit"))
        scope.addArgumentValue(DatabaseChangelogCommandStep.CHANGELOG_PARAMETERS, configured)

        when:
        def parameters = parametersFor(scope, database)

        then:
        parameters.getContexts().toString() == "test"
        parameters.getLabels().getOriginalString() == "unit"

        cleanup:
        database.close()
    }

    /**
     * Test that verifies the fix for issue #7602.
     * When a user creates ChangeLogParameters without a database and passes it via CommandScope,
     * the database filter should still be set correctly so that dbms-specific properties
     * in the changelog are resolved correctly.
     */
    def "user-provided ChangeLogParameters should have database filter set for dbms resolution"() {
        given: "A user-created ChangeLogParameters without a database, and a PostgreSQL database"
        def postgresDb = new PostgresDatabase()
        
        // User creates their own ChangeLogParameters (as described in issue #7602)
        def userParams = new ChangeLogParameters()
        userParams.set("description", "An DBMS specialized in storing and retrieving data.")
        
        // At this point, userParams.getDatabase() is null
        expect: "userParams has no database filter set"
        userParams.getDatabase() == null
        
        when: "getChangeLogParameters is called with user params and postgres database"
        def commandScope = new CommandScope("update")
        commandScope.addArgumentValue(DatabaseChangelogCommandStep.CHANGELOG_PARAMETERS, userParams)
        
        // Use reflection to call the actual private method
        Method method = DatabaseChangelogCommandStep.getDeclaredMethod(
            "getChangeLogParameters",
            CommandScope,
            liquibase.database.Database
        )
        method.setAccessible(true)
        
        def step = new DatabaseChangelogCommandStep()
        def changeLogParams = (ChangeLogParameters) method.invoke(step, commandScope, postgresDb)
        
        then: "the database filter should be set to postgres's short name"
        changeLogParams.getDatabase() == "postgresql"
        
        cleanup:
        postgresDb.close()
    }
}
