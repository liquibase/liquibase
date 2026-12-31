package liquibase.changelog;

import liquibase.Scope;
import liquibase.database.Database;
import liquibase.exception.UnexpectedLiquibaseException;
import liquibase.plugin.AbstractPluginFactory;
import liquibase.plugin.Plugin;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ChangeLogHistoryServiceFactory extends AbstractPluginFactory<ChangeLogHistoryService> {

    private final List<ChangeLogHistoryService> explicitRegistered = new ArrayList<>();
    private final Map<Database, Binding> services = new ConcurrentHashMap<>();

    /**
     * @deprecated Instead use Scope.getCurrentScope().getSingleton(ChangeLogHistoryServiceFactory.class)
     */
    @Deprecated
    public static synchronized ChangeLogHistoryServiceFactory getInstance() {
        return Scope.getCurrentScope().getSingleton(ChangeLogHistoryServiceFactory.class);
    }

    private ChangeLogHistoryServiceFactory() {
    }

    @Override
    protected Class<ChangeLogHistoryService> getPluginClass() {
        return ChangeLogHistoryService.class;
    }

    @Override
    protected int getPriority(final ChangeLogHistoryService changeLogHistoryService, final Object... args) {
        Database database = (Database) args[0];
        if (changeLogHistoryService.supports(database)) {
            return changeLogHistoryService.getPriority();
        } else {
            return Plugin.PRIORITY_NOT_APPLICABLE;
        }
    }

    @Override
    public synchronized void register(final ChangeLogHistoryService plugin) {
        super.register(plugin);
        explicitRegistered.add(plugin);
    }


    /**
     * Registers a {@link ChangeLogHistoryService} that is already fully configured for the given database
     * (e.g. an offline/simulated connection's history service), bypassing {@link #getPlugin(Object...)}'s
     * generic type/priority-based lookup. That lookup can't distinguish between multiple pre-configured
     * instances of the same class and priority registered concurrently for different databases - it only
     * ever kept one, handing it out for every database.
     */
    public synchronized void registerForDatabase(Database database, ChangeLogHistoryService service) {
        services.put(database, new Binding(database, service, false));
    }

    public synchronized ChangeLogHistoryService getChangeLogService(Database database) {
            // Databases sharing a connection are equal, yet each has its own liquibase schema: a service
            // built here for one of them reads the other's history, so it is only reused by its own database.
            Binding binding = services.get(database);
            if (binding != null) {
                if (!binding.rebuildable || binding.database == database) {
                    return binding.service;
                }
                binding.service.reset();
                services.remove(database);
            }

            ChangeLogHistoryService plugin = getPlugin(database);

            if (plugin == null) {
                throw new UnexpectedLiquibaseException("Cannot find ChangeLogHistoryService for " +
                    database.getShortName());
            }

            try {
                Class<? extends ChangeLogHistoryService> aClass = plugin.getClass();
                ChangeLogHistoryService service;
                boolean rebuildable = true;
                try {
                    aClass.getConstructor();
                    service = aClass.getConstructor().newInstance();
                    service.setDatabase(database);
                } catch (NoSuchMethodException e) {
                    // must have been manually added to the registry and so already configured.
                    service = plugin;
                    rebuildable = false;
                }

                services.put(database, new Binding(database, service, rebuildable));
                return service;
            } catch (Exception e) {
                throw new UnexpectedLiquibaseException(e);
            }
    }

    /**
     * Removes the given service from the plugin registry, so it is no longer a candidate for
     * {@link #getChangeLogService(Database)} lookups that have not already been cached.
     */
    public synchronized void unregister(final ChangeLogHistoryService service) {
        removeInstance(service);
    }

    /**
     * Invalidates the {@link ChangeLogHistoryService} cached for just the given database, as opposed to
     * {@link #resetAll()} which invalidates and drops every database's entry. Since this factory is a
     * single JVM-wide singleton, resetAll() called from one execution's cleanup would otherwise discard
     * other concurrently running executions' (different database's) services too.
     * <p>
     * The entry is reset in place rather than removed: {@link liquibase.database.OfflineConnection}
     * registers a service that {@link #getPlugin} cannot rebuild, whereas the stale data a finishing
     * command wants dropped is exactly what {@link ChangeLogHistoryService#reset()} clears.
     */
    public synchronized void resetDatabase(Database database) {
        Binding binding = services.get(database);
        if (binding != null) {
            binding.service.reset();
        }
    }

    /**
     * Resets and drops the {@link ChangeLogHistoryService} of just the given database. Where
     * {@link #resetDatabase(Database)} keeps the service bound to the database for the database's lifetime,
     * this ends that binding, and is called once the database is closed: as this factory is a single
     * JVM-wide singleton, an entry left behind keeps the closed database - and through its connection
     * whatever the connection references - reachable for the life of the JVM.
     * <p>
     * Calling this while the database's connection is still open is the cheap path: the entry is found by
     * key. {@link liquibase.database.jvm.JdbcConnection}'s hashCode changes when its underlying connection
     * is closed, after which the entry can no longer be found by key and is found by a scan instead.
     * <p>
     * A service registered through {@link #registerForDatabase} is dropped as well and cannot be rebuilt, so
     * a database on an {@link liquibase.database.OfflineConnection} cannot be used again after it is closed.
     */
    public synchronized void removeDatabase(Database database) {
        Binding binding = services.remove(database);
        if (binding == null) {
            binding = removeWithChangedHash(database);
        }
        if (binding != null) {
            binding.service.reset();
        }
    }

    // Lookups use the key's current hashCode, so an entry whose connection closed goes by re-adding the others.
    private Binding removeWithChangedHash(Database database) {
        List<Binding> bindings = new ArrayList<>(services.values());
        Binding removed = null;
        for (Binding binding : bindings) {
            if (binding.database.equals(database)) {
                removed = binding;
                break;
            }
        }
        if (removed != null) {
            bindings.remove(removed);
            services.clear();
            bindings.forEach(binding -> services.put(binding.database, binding));
        }
        return removed;
    }

    /**
     * Resets and drops every database's {@link ChangeLogHistoryService}, discovered and
     * {@link #registerForDatabase} registered alike. This is a full JVM-wide teardown; cleanup paths
     * belonging to a single execution should use {@link #resetDatabase(Database)} instead, so they
     * don't discard other concurrently running executions' services.
     */
    public synchronized void resetAll() {
        for (ChangeLogHistoryService changeLogHistoryService : findAllInstances()) {
            changeLogHistoryService.reset();
        }
        // Services registered for a database never enter the plugin registry, so findAllInstances()
        // above does not cover them. reset() is idempotent, so overlap between the two is harmless.
        services.values().forEach(binding -> binding.service.reset());
        services.clear();
        // unregister all self-registered
        explicitRegistered.forEach(this::removeInstance);
        explicitRegistered.clear();
    }

    /**
     * A cached service, the database instance it is bound to, and whether this factory can build
     * another one like it. A service that came in already configured cannot be rebuilt.
     */
    private static final class Binding {
        private final Database database;
        private final ChangeLogHistoryService service;
        private final boolean rebuildable;

        private Binding(Database database, ChangeLogHistoryService service, boolean rebuildable) {
            this.database = database;
            this.service = service;
            this.rebuildable = rebuildable;
        }
    }
}

