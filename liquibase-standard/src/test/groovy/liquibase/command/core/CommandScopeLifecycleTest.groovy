package liquibase.command.core

import liquibase.Scope
import liquibase.command.CommandScope
import liquibase.command.core.helpers.DatabaseChangelogCommandStep
import liquibase.command.core.helpers.DbUrlConnectionArgumentsCommandStep
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement

class CommandScopeLifecycleTest extends Specification {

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
}
