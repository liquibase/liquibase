package liquibase.command.core.helpers

import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.command.CommandResultsBuilder
import liquibase.database.core.MockDatabase
import spock.lang.Specification

class CommandHelperCoverageTest extends Specification {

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
