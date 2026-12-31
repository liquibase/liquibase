package liquibase.command

import liquibase.Scope
import liquibase.command.core.UpdateCommandStep
import liquibase.command.core.helpers.DbUrlConnectionArgumentsCommandStep
import liquibase.extension.testing.testsystem.DatabaseTestSystem
import liquibase.extension.testing.testsystem.TestSystemFactory
import liquibase.extension.testing.testsystem.spock.LiquibaseIntegrationTest
import liquibase.resource.SearchPathResourceAccessor
import spock.lang.Shared
import spock.lang.Specification

@LiquibaseIntegrationTest
class PostgresIdentityAlwaysDataIntegrationTest extends Specification {

    private static final String CHANGELOG = "changelogs/pgsql/update/identity-always-data.xml"

    @Shared
    private DatabaseTestSystem postgres = (DatabaseTestSystem) Scope.getCurrentScope()
            .getSingleton(TestSystemFactory.class)
            .getTestSystem("postgresql")

    def "insert, loadData and loadUpdateData store explicit ids in GENERATED ALWAYS identity columns (#8084)"() {
        given:
        def customSchema = "identity_always_" + System.currentTimeMillis()
        def connection = postgres.getDatabaseFromFactory().getConnection()
        connection.createStatement().execute("CREATE SCHEMA " + customSchema)
        connection.commit()
        def resourceAccessor = new SearchPathResourceAccessor(".,target/test-classes")

        when:
        Scope.child([(Scope.Attr.resourceAccessor.name()): resourceAccessor], {
            CommandScope update = new CommandScope(UpdateCommandStep.COMMAND_NAME)
            update.addArgumentValue(DbUrlConnectionArgumentsCommandStep.URL_ARG, postgres.getConnectionUrl())
            update.addArgumentValue(DbUrlConnectionArgumentsCommandStep.USERNAME_ARG, postgres.getUsername())
            update.addArgumentValue(DbUrlConnectionArgumentsCommandStep.PASSWORD_ARG, postgres.getPassword())
            update.addArgumentValue(DbUrlConnectionArgumentsCommandStep.DEFAULT_SCHEMA_NAME_ARG, customSchema)
            update.addArgumentValue(UpdateCommandStep.CHANGELOG_FILE_ARG, CHANGELOG)
            update.execute()
        } as Scope.ScopedRunner)

        then:
        ids(connection, customSchema, "always_insert") == [10]
        ids(connection, customSchema, "always_load_prepared") == [20, 21]
        ids(connection, customSchema, "always_load_plain") == [20, 21]
        ids(connection, customSchema, "always_load_update") == [20, 21]

        cleanup:
        connection.rollback()
        connection.createStatement().execute("DROP SCHEMA IF EXISTS " + customSchema + " CASCADE")
        connection.commit()
    }

    private static List<Integer> ids(connection, String schema, String table) {
        def rs = connection.createStatement().executeQuery("SELECT id FROM ${schema}.${table} ORDER BY id")
        def result = []
        while (rs.next()) {
            result.add(rs.getInt(1))
        }
        return result
    }
}
