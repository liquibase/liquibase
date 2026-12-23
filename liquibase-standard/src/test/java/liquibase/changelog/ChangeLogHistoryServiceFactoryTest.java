package liquibase.changelog;

import liquibase.Scope;
import liquibase.database.DatabaseConnection;
import liquibase.database.core.PostgresDatabase;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

public class ChangeLogHistoryServiceFactoryTest {

    private ChangeLogHistoryServiceFactory factory;

    @Before
    public void setUp() {
        factory = Scope.getCurrentScope().getSingleton(ChangeLogHistoryServiceFactory.class);
        factory.resetAll();
    }

    /**
     * The factory is a JVM-wide singleton, so a plugin registered by a test would otherwise stay
     * around for the test classes that run after this one.
     */
    @After
    public void tearDown() {
        factory.resetAll();
    }

    /**
     * Regression test for cross-module state corruption in parallel (-T) Maven reactor builds:
     * two pre-configured services registered for two different databases must resolve back to
     * their own database, not collapse into a single shared instance. Before the fix, registering
     * through the generic {@link ChangeLogHistoryServiceFactory#register(ChangeLogHistoryService)}
     * path let {@link liquibase.plugin.AbstractPluginFactory#getPlugins} silently collapse both
     * registrations into one, because its TreeSet orders candidates by (priority, class name) and
     * both services share the same class and priority.
     */
    @Test
    public void registerForDatabaseIsolatesInstancesPerDatabase() {
        PostgresDatabase databaseA = new PostgresDatabase();
        PostgresDatabase databaseB = new PostgresDatabase();
        ChangeLogHistoryService serviceA = new StandardChangeLogHistoryService();
        serviceA.setDatabase(databaseA);
        ChangeLogHistoryService serviceB = new StandardChangeLogHistoryService();
        serviceB.setDatabase(databaseB);

        factory.registerForDatabase(databaseA, serviceA);
        factory.registerForDatabase(databaseB, serviceB);

        assertThat(factory.getChangeLogService(databaseA)).isSameAs(serviceA);
        assertThat(factory.getChangeLogService(databaseB)).isSameAs(serviceB);
        assertThat(factory.getChangeLogService(databaseA))
                .isNotSameAs(factory.getChangeLogService(databaseB));
    }

    /**
     * Regression test: {@link ChangeLogHistoryServiceFactory#resetDatabase} must invalidate only the
     * given database's service, unlike {@link ChangeLogHistoryServiceFactory#resetAll()} which (by
     * design) invalidates and drops every database's entry. Several command-step cleanUp() paths used
     * to call the blanket resetAll() on every command completion; since this factory is a single
     * JVM-wide singleton (since #7877), that discarded other concurrently-running Maven modules'
     * cached services too.
     */
    @Test
    public void resetDatabaseOnlyAffectsGivenDatabase() {
        PostgresDatabase databaseA = new PostgresDatabase();
        PostgresDatabase databaseB = new PostgresDatabase();
        RecordingChangeLogHistoryService serviceA = new RecordingChangeLogHistoryService();
        serviceA.setDatabase(databaseA);
        RecordingChangeLogHistoryService serviceB = new RecordingChangeLogHistoryService();
        serviceB.setDatabase(databaseB);

        factory.registerForDatabase(databaseA, serviceA);
        factory.registerForDatabase(databaseB, serviceB);

        factory.resetDatabase(databaseA);

        assertThat(serviceA.resetCount).isEqualTo(1);
        assertThat(serviceB.resetCount).isZero();
    }

    /**
     * resetDatabase() resets the service in place rather than evicting it. The binding survives, so a
     * database used for more than one command in the same JVM run - e.g. an offline connection, whose
     * service the generic plugin lookup cannot rebuild - keeps its own service for the next command
     * instead of silently falling back to StandardChangeLogHistoryService.
     */
    @Test
    public void resetDatabaseKeepsTheServiceBoundToItsDatabase() {
        PostgresDatabase database = new PostgresDatabase();
        ChangeLogHistoryService service = new StandardChangeLogHistoryService();
        service.setDatabase(database);
        factory.registerForDatabase(database, service);

        factory.resetDatabase(database);

        assertThat(factory.getChangeLogService(database)).isSameAs(service);
    }

    /**
     * A service registered for a database never enters the plugin registry, so resetAll()'s loop over
     * findAllInstances() does not reach it. It must still be reset before the map is cleared, or a full
     * teardown would silently drop it without invalidating it.
     */
    @Test
    public void resetAllResetsServicesRegisteredForADatabase() {
        PostgresDatabase database = new PostgresDatabase();
        RecordingChangeLogHistoryService registered = new RecordingChangeLogHistoryService();
        registered.setDatabase(database);
        factory.registerForDatabase(database, registered);

        factory.resetAll();

        assertThat(registered.resetCount).isEqualTo(1);
    }

    /**
     * Two databases sharing a connection are equal, but each one carries its own liquibase schema, so
     * each must get a service bound to itself and not the one built for the other.
     */
    @Test
    public void databasesSharingAConnectionGetTheirOwnService() {
        DatabaseConnection connection = mock(DatabaseConnection.class);
        PostgresDatabase schema1 = new PostgresDatabase();
        schema1.setConnection(connection);
        schema1.setLiquibaseSchemaName("schema1");
        PostgresDatabase schema2 = new PostgresDatabase();
        schema2.setConnection(connection);
        schema2.setLiquibaseSchemaName("schema2");

        StandardChangeLogHistoryService service1 = (StandardChangeLogHistoryService) factory.getChangeLogService(schema1);
        factory.resetDatabase(schema1);
        StandardChangeLogHistoryService service2 = (StandardChangeLogHistoryService) factory.getChangeLogService(schema2);

        assertThat(service1.getLiquibaseSchemaName()).isEqualTo("schema1");
        assertThat(service2.getLiquibaseSchemaName()).isEqualTo("schema2");
        assertThat(factory.getChangeLogService(schema2)).isSameAs(service2);
    }

    /**
     * A service registered for a database cannot be rebuilt by the plugin lookup, so it is handed to
     * every database equal to the one it was registered for.
     */
    @Test
    public void registeredServiceIsKeptForAnEqualDatabase() {
        DatabaseConnection connection = mock(DatabaseConnection.class);
        PostgresDatabase registeredFor = new PostgresDatabase();
        registeredFor.setConnection(connection);
        PostgresDatabase sameConnection = new PostgresDatabase();
        sameConnection.setConnection(connection);
        ChangeLogHistoryService service = new StandardChangeLogHistoryService();
        service.setDatabase(registeredFor);
        factory.registerForDatabase(registeredFor, service);

        assertThat(factory.getChangeLogService(sameConnection)).isSameAs(service);
    }

    /**
     * A plugin without a no-arg constructor is handed out as it is, to every database it supports, so
     * a lookup by an equal database must not reset it under the databases already using it.
     */
    @Test
    public void pluginThatCannotBeRebuiltIsNotResetByAnEqualDatabase() {
        PreconfiguredChangeLogHistoryService plugin = new PreconfiguredChangeLogHistoryService("preconfigured");
        factory.register(plugin);
        DatabaseConnection connection = mock(DatabaseConnection.class);
        PostgresDatabase first = new PostgresDatabase();
        first.setConnection(connection);
        PostgresDatabase second = new PostgresDatabase();
        second.setConnection(connection);

        assertThat(factory.getChangeLogService(first)).isSameAs(plugin);
        assertThat(factory.getChangeLogService(second)).isSameAs(plugin);
        assertThat(plugin.resetCount).isZero();
    }

    private static class PreconfiguredChangeLogHistoryService extends StandardChangeLogHistoryService {
        private int resetCount;

        /**
         * The parameter is not used. It is only here so the class has no no-arg constructor, which is
         * what stops the factory from building another instance.
         */
        PreconfiguredChangeLogHistoryService(String name) {
        }

        @Override
        public int getPriority() {
            return PRIORITY_DATABASE + 100;
        }

        @Override
        public void reset() {
            resetCount++;
            super.reset();
        }
    }

    private static class RecordingChangeLogHistoryService extends StandardChangeLogHistoryService {
        private int resetCount;

        @Override
        public void reset() {
            resetCount++;
            super.reset();
        }
    }
}
