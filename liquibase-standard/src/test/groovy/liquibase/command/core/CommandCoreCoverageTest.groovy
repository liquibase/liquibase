package liquibase.command.core

import liquibase.Contexts
import liquibase.UpdateSummaryEnum
import liquibase.LabelExpression
import liquibase.changelog.ChangeLogIterator
import liquibase.changelog.filter.ContextChangeSetFilter
import liquibase.changelog.filter.DbmsChangeSetFilter
import liquibase.changelog.filter.IgnoreChangeSetFilter
import liquibase.changelog.filter.LabelChangeSetFilter
import liquibase.changelog.filter.ShouldRunChangeSetFilter
import liquibase.command.CommandScope
import liquibase.command.core.helpers.DbUrlConnectionArgumentsCommandStep
import liquibase.command.core.helpers.DbUrlConnectionCommandStep
import liquibase.database.core.MockDatabase
import spock.lang.Specification
import spock.lang.Unroll

class CommandCoreCoverageTest extends Specification {

    @Unroll
    def "removeQueryParameters handles #url"() {
        expect:
        DbUrlConnectionCommandStep.removeQueryParameters(url) == expected

        where:
        url                                 | expected
        null                                | null
        ""                                  | ""
        "jdbc:h2:mem:test"                  | "jdbc:h2:mem:test"
        "jdbc:h2:mem:test?x=1"              | "jdbc:h2:mem:test"
        "jdbc:postgresql://h/db?user=a"     | "jdbc:postgresql://h/db"
    }

    def "db url argument definitions are available"() {
        expect:
        DbUrlConnectionArgumentsCommandStep.DATABASE_ARG != null
        DbUrlConnectionArgumentsCommandStep.URL_ARG != null
        DbUrlConnectionArgumentsCommandStep.USERNAME_ARG != null
        DbUrlConnectionArgumentsCommandStep.PASSWORD_ARG != null
        DbUrlConnectionArgumentsCommandStep.DRIVER_ARG != null
        DbUrlConnectionArgumentsCommandStep.SKIP_DATABASE_STEP_ARG != null
        DbUrlConnectionCommandStep.COMMAND_NAME == ["dbUrlConnectionCommandStep"] as String[]
    }

    def "update filters contain context, label, dbms and ignore filters"() {
        given:
        def step = new TestUpdateStep()
        def filters = step.getStandardChangelogIteratorFilters(new MockDatabase(), new Contexts(), new LabelExpression())

        expect:
        filters.size() == 4
        filters[0] instanceof ContextChangeSetFilter
        filters[1] instanceof LabelChangeSetFilter
        filters[2] instanceof DbmsChangeSetFilter
        filters[3] instanceof IgnoreChangeSetFilter
    }

    def "status iterator adds the should-run filter"() {
        given:
        def step = new TestUpdateStep()
        def changeLog = new liquibase.changelog.DatabaseChangeLog("x.xml")

        when:
        def iterator = step.getStatusChangelogIterator(new CommandScope("update"), new MockDatabase(), new Contexts(), new LabelExpression(), changeLog)

        then:
        iterator instanceof liquibase.changelog.StatusChangeLogIterator
    }

    def "standard iterator is built from the provided changelog"() {
        given:
        def step = new TestUpdateStep()
        def changeLog = new liquibase.changelog.DatabaseChangeLog("x.xml")

        when:
        def iterator = step.getStandardChangelogIterator(new CommandScope("update"), new MockDatabase(), new Contexts(), new LabelExpression(), changeLog)

        then:
        iterator instanceof ChangeLogIterator
    }

    def "unexpected changes command declares its name"() {
        expect:
        UnexpectedChangesetsCommandStep.COMMAND_NAME == ["unexpectedChangesets"] as String[]
        UnexpectedChangesetsCommandStep.VERBOSE_ARG != null
    }
}

class TestUpdateStep extends AbstractUpdateCommandStep {
    @Override
    String getChangelogFileArg(CommandScope commandScope) { return null }

    @Override
    String getContextsArg(CommandScope commandScope) { return null }

    @Override
    String getLabelFilterArg(CommandScope commandScope) { return null }

    @Override
    String[] getCommandName() { return ["test"] as String[] }

    @Override
    UpdateSummaryEnum getShowSummary(CommandScope commandScope) { return null }

    @Override
    String[][] defineCommandNames() { return [["test"] as String[]] as String[][] }
}
