package liquibase.lockservice;

import liquibase.Scope;
import liquibase.database.Database;
import liquibase.exception.UnexpectedLiquibaseException;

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
     * table somewhere else needs a service of its own.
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
        LockTableLocation location = LockTableLocation.of(database);
        for (Binding binding : bindings) {
            if (binding.location.equals(location)) {
                return binding;
            }
        }
        return null;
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
     * Invalidates and drops the {@link LockService} cached for just the given database, as opposed to
     * {@link #resetAll()} which drops every database's along with this factory's JVM-wide singleton.
     * Cleanup paths belonging to a single execution should use this, so they don't discard other
     * concurrently running executions' (different database's) lock services: a service dropped while
     * its execution still holds the changelog lock reports {@link LockService#hasChangeLogLock()} as
     * false, so that execution skips its release and leaves the DATABASECHANGELOGLOCK row set.
     * <p>
     * The entry is removed rather than reset in place: unlike
     * {@link liquibase.changelog.ChangeLogHistoryServiceFactory}, every service this factory hands out
     * is built on demand by {@link #getLockService(Database)}, so nothing is lost by dropping it, and
     * keeping the map free of finished databases keeps it from growing for the life of the JVM.
     */
    public synchronized void resetDatabase(Database database) {
        List<Binding> bindings = openLockServices.get(database);
        if (bindings == null) {
            return;
        }
        Binding binding = findBinding(bindings, database);
        if (binding != null) {
            bindings.remove(binding);
            binding.lockService.reset();
        }
        if (bindings.isEmpty()) {
            openLockServices.remove(database);
        }
    }

    /**
     * Resets every {@link LockService} this factory knows about and drops the JVM-wide singleton. This
     * is a full teardown; cleanup paths belonging to a single execution should use
     * {@link #resetDatabase(Database)} instead.
     */
    public synchronized void resetAll() {
        for (LockService lockService : registry) {
            lockService.reset();
        }
        // registry holds only the prototypes discovered by the service locator, never the per-database
        // instances getLockService() creates from them -- which are the ones that actually hold locks.
        // reset() is idempotent, so any overlap between the two is harmless.
        openLockServices.values().forEach(bindings -> bindings.forEach(binding -> binding.lockService.reset()));
        openLockServices.clear();
        reset();
    }

    /**
     * A lock service, the database instance it was built for and where that database kept its lock
     * table at that moment.
     */
    private static final class Binding {
        private final Database database;
        private final LockService lockService;
        private final LockTableLocation location;

        private Binding(Database database, LockService lockService) {
            this.database = database;
            this.lockService = lockService;
            this.location = LockTableLocation.of(database);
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

        private static LockTableLocation of(Database database) {
            return new LockTableLocation(database.getLiquibaseCatalogName(), database.getLiquibaseSchemaName(),
                    database.getDatabaseChangeLogLockTableName());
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
