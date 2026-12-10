package liquibase.command.core

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement
import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Scope
import liquibase.UpdateSummaryEnum
import liquibase.changelog.ChangeLogIterator
import liquibase.changelog.filter.ContextChangeSetFilter
import liquibase.changelog.filter.DbmsChangeSetFilter
import liquibase.changelog.filter.IgnoreChangeSetFilter
import liquibase.changelog.filter.LabelChangeSetFilter
import liquibase.changelog.filter.ShouldRunChangeSetFilter
import liquibase.command.CommandScope
import liquibase.command.core.helpers.DatabaseChangelogCommandStep
import liquibase.command.core.helpers.DbUrlConnectionArgumentsCommandStep
import liquibase.command.core.helpers.DbUrlConnectionCommandStep
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.database.core.MockDatabase
import liquibase.exception.LiquibaseException
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification
import spock.lang.Unroll

class CommandCoreBehaviorTest extends Specification {

    // ---- merged from ExecuteSqlCommandStepBusinessTest.groovy ----


    def "SQL string is returned unchanged"() {
        expect:
        ExecuteSqlCommandStep.getSqlFromSource("select * from account", null) == "select * from account"
        ExecuteSqlCommandStep.getSqlFromSource(null, null) == null
    }

    def "missing SQL file is reported with its path"() {
        when:
        ExecuteSqlCommandStep.getSqlFromSource(null, "liquibase/change/core/does-not-exist.sql")

        then:
        def error = thrown(LiquibaseException)
        error.message.contains("does-not-exist.sql")
    }

    @Unroll
    def "explicit delimiter #delimiter is returned unchanged"() {
        expect:
        ExecuteSqlCommandStep.getEndDelimiter(delimiter) == delimiter

        where:
        delimiter << [";", "GO", '$$']
    }

    // ---- merged from CommandScopeLifecycleTest.groovy ----


    private Database database
    private String url
    private ClassLoaderResourceAccessor accessor

    def setup() {
        url = "jdbc:h2:mem:scope-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        accessor = new ClassLoaderResourceAccessor()
        database = DatabaseFactory.getInstance().openDatabase(url, "sa", "", null, null, null, null, accessor)
    }

    def cleanup() {
        try { database?.close() } catch (Exception ignored) {}
    }

    private void execute(CommandScope command) {
        command.addArgumentValue(DbUrlConnectionArgumentsCommandStep.URL_ARG, url)
                .addArgumentValue(DbUrlConnectionArgumentsCommandStep.USERNAME_ARG, "sa")
                .addArgumentValue(DbUrlConnectionArgumentsCommandStep.PASSWORD_ARG, "")
                .addArgumentValue(DatabaseChangelogCommandStep.CHANGELOG_FILE_ARG,
                        "liquibase/command/core/command-scope.xml")
        Scope.child([(Scope.Attr.resourceAccessor.name()): accessor],
                new Scope.ScopedRunner() {
                    void run() { command.execute() }
                })
    }

    private int count(String sql) {
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement s = c.createStatement();
             ResultSet r = s.executeQuery(sql)) {
            r.next()
            return r.getInt(1)
        }
    }

    def "update command applies all pending changesets"() {
        when:
        execute(new CommandScope("update"))

        then:
        count("SELECT COUNT(*) FROM DATABASECHANGELOG") == 2
    }

    def "updateCount command applies one change set"() {
        when:
        def command = new CommandScope("updateCount")
        command.addArgumentValue(UpdateCountCommandStep.COUNT_ARG, 1)
        execute(command)

        then:
        count("SELECT COUNT(*) FROM DATABASECHANGELOG") == 1
    }

    def "rollbackCount command removes the last change set"() {
        given:
        def update = new CommandScope("updateCount")
        update.addArgumentValue(UpdateCountCommandStep.COUNT_ARG, 1)
        execute(update)

        when:
        def rollback = new CommandScope("rollbackCount")
        rollback.addArgumentValue(RollbackCountCommandStep.COUNT_ARG, 1)
        execute(rollback)

        then:
        count("SELECT COUNT(*) FROM DATABASECHANGELOG") == 0
    }

    // ---- merged from CommandCoreCoverageTest.groovy ----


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
