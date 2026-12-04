package liquibase.lockservice;

import liquibase.Scope;
import liquibase.database.Database;
import liquibase.exception.UnexpectedLiquibaseException;
import liquibase.structure.core.Catalog;
import liquibase.structure.core.Schema;
import liquibase.structure.core.Table;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * @author John Sanda
 */
public class LockServiceFactory {

    private static LockServiceFactory instance;

	  private final List<LockService> registry = new ArrayList<>();

	  private final Map<Database, List<Binding>> openLockServices = new ConcurrentHashMap<>();

	  public static synchronized LockServiceFactory getInstance() {
        if (instance == null) {
			      instance = new LockServiceFactory();
		    }
		    return instance;
    }

    /**
     * Set the instance used by this singleton. Used primarily for testing.
     */
    public static synchronized void setInstance(LockServiceFactory lockServiceFactory) {
        LockServiceFactory.instance = lockServiceFactory;
    }

    public static synchronized void reset() {
        instance = null;
    }

    private LockServiceFactory() {
		    try {
			      for (LockService lockService : Scope.getCurrentScope().getServiceLocator().findInstances(LockService.class)) {
				        register(lockService);
			      }
        } catch (Exception e) {
		    	  throw new RuntimeException(e);
        }
	  }

    public void register(LockService lockService) {
        registry.add(0, lockService);
    }

    /**
     * Returns the {@link LockService} of the given database. Databases sharing a connection are equal,
     * so the service is first looked up by the database instance it was built for. Another instance
     * shares that service only while both keep their lock table in the same place: sharing is what
     * lets it see a lock already taken through the same connection, but a database with its lock
     * table somewhere else needs a service of its own. When the place cannot be told, the instances
     * share.
     */
    public synchronized LockService getLockService(Database database) {
        List<Binding> bindings = openLockServices.computeIfAbsent(database, key -> new ArrayList<>());
        Binding binding = findBinding(bindings, database);
        if (binding == null) {
            binding = new Binding(database, createLockService(database));
            bindings.add(binding);
        }
        return binding.lockService;
    }

    private Binding findBinding(List<Binding> bindings, Database database) {
        for (Binding binding : bindings) {
            if (binding.database == database) {
                return binding;
            }
        }
        if (bindings.isEmpty()) {
            return null;
        }
        try {
            LockTableLocation location = LockTableLocation.of(database);
            for (Binding binding : bindings) {
                if (LockTableLocation.of(binding.database).equals(location)) {
                    return binding;
                }
            }
            return null;
        } catch (RuntimeException e) {
            // resolving the names can need the connection, which may be gone by the time a cleanup asks
            return bindings.get(0);
        }
    }

    private LockService createLockService(Database database) {
        SortedSet<LockService> foundServices = new TreeSet<>((o1, o2) -> -1 * Integer.compare(o1.getPriority(), o2.getPriority()));

        for (LockService lockService : registry) {
            if (lockService.supports(database)) {
                foundServices.add(lockService);
            }
        }

        if (foundServices.isEmpty()) {
            throw new UnexpectedLiquibaseException("Cannot find LockService for " + database.getShortName());
        }

        try {
            LockService lockService = foundServices.iterator().next().getClass().getConstructor().newInstance();
            lockService.setDatabase(database);
            return lockService;
        } catch (Exception e) {
            throw new UnexpectedLiquibaseException(e);
        }
    }

    /**
     * Invalidates and drops the {@link LockService} the given database is using, as opposed to
     * {@link #resetAll()} which drops every database's along with this factory's JVM-wide singleton.
     * Cleanup paths belonging to a single execution should use this, so they don't discard other
     * concurrently running executions' (different database's) lock services: a service dropped while
     * its execution still holds the changelog lock reports {@link LockService#hasChangeLogLock()} as
     * false, so that execution skips its release and leaves the DATABASECHANGELOGLOCK row set.
     * <p>
     * The entry is removed rather than reset in place: unlike
     * {@link liquibase.changelog.ChangeLogHistoryServiceFactory}, every service this factory hands out
     * is built on demand by {@link #getLockService(Database)}, so nothing is lost by dropping it, and
     * dropping the services of finished databases keeps the map from growing for the life of the JVM.
     */
    public void resetDatabase(Database database) {
        LockService lockService = removeLockService(database);
        if (lockService != null) {
            // outside the monitor: a reset can go to the database
            lockService.reset();
        }
    }

    private synchronized LockService removeLockService(Database database) {
        List<Binding> bindings = openLockServices.get(database);
        if (bindings == null) {
            return null;
        }
        Binding binding = findBinding(bindings, database);
        if (binding != null) {
            bindings.remove(binding);
        }
        if (bindings.isEmpty()) {
            openLockServices.remove(database);
        }
        return binding == null ? null : binding.lockService;
    }

    /**
     * Resets every {@link LockService} this factory knows about and drops the JVM-wide singleton. This
     * is a full teardown; cleanup paths belonging to a single execution should use
     * {@link #resetDatabase(Database)} instead.
     */
    public void resetAll() {
        for (LockService lockService : registry) {
            lockService.reset();
        }
        // registry holds only the prototypes discovered by the service locator, never the per-database
        // instances getLockService() creates from them -- which are the ones that actually hold locks.
        // reset() is idempotent, so any overlap between the two is harmless.
        removeAllLockServices().forEach(LockService::reset);
        reset();
    }

    private synchronized List<LockService> removeAllLockServices() {
        List<LockService> lockServices = new ArrayList<>();
        openLockServices.values().forEach(bindings -> bindings.forEach(binding -> lockServices.add(binding.lockService)));
        openLockServices.clear();
        return lockServices;
    }

    /**
     * A lock service and the database instance it was built for.
     */
    private static final class Binding {
        private final Database database;
        private final LockService lockService;

        private Binding(Database database, LockService lockService) {
            this.database = database;
            this.lockService = lockService;
        }
    }

    private static final class LockTableLocation {
        private final String catalog;
        private final String schema;
        private final String table;

        private LockTableLocation(String catalog, String schema, String table) {
            this.catalog = catalog;
            this.schema = schema;
            this.table = table;
        }

        /**
         * The names as the database resolves them, so names written in another case still match.
         */
        private static LockTableLocation of(Database database) {
            return new LockTableLocation(
                    database.correctObjectName(database.getLiquibaseCatalogName(), Catalog.class),
                    database.correctObjectName(database.getLiquibaseSchemaName(), Schema.class),
                    database.correctObjectName(database.getDatabaseChangeLogLockTableName(), Table.class));
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof LockTableLocation)) {
                return false;
            }
            LockTableLocation that = (LockTableLocation) o;
            return Objects.equals(catalog, that.catalog) && Objects.equals(schema, that.schema)
                    && Objects.equals(table, that.table);
        }

        @Override
        public int hashCode() {
            return Objects.hash(catalog, schema, table);
        }
    }
}
