package liquibase.lockservice

import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.sql.Statement
import liquibase.GlobalConfiguration
import liquibase.Scope
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.database.core.H2Database
import liquibase.database.core.PostgresDatabase
import liquibase.exception.LockException
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification

class LockServiceBehaviorTest extends Specification {

    // ---- merged from PostgreSQLSessionLockServiceBugFixRegressionTest.groovy ----


    def "missing lock table name is reported as a lock error"() {
        given:
        def database = Mock(PostgresDatabase) {
            getLiquibaseSchemaName() >> "schema"
            getDatabaseChangeLogLockTableName() >> null
        }
        def service = new PostgreSQLSessionLockService()
        service.setDatabase(database)
        def method = PostgreSQLSessionLockService.getDeclaredMethod("getChangeLogLockId")
        method.setAccessible(true)

        when:
        try {
            method.invoke(service)
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.cause
        }

        then:
        LockException error = thrown()
        error.message.contains("lock table name")
    }

    // ---- merged from LockServiceBusinessRequirementsTest.groovy ----


    private Database database
    private LockService lockService
    private String url

    def setup() {
        url = "jdbc:h2:mem:lock-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        database = DatabaseFactory.getInstance().openDatabase(url, "sa", "",
                null, null, null, null, new ClassLoaderResourceAccessor())
        lockService = LockServiceFactory.getInstance().getLockService(database)
        lockService.init()
    }

    def cleanup() {
        try { lockService?.reset() } catch (Exception ignored) {}
        try { database?.close() } catch (Exception ignored) {}
    }

    def "lock service acquires, reports and releases the changelog lock"() {
        when:
        def acquired = lockService.acquireLock()
        def listed = lockService.listLocks()

        then:
        acquired
        lockService.hasChangeLogLock()
        listed.length == 1
        listed[0].lockedBy != null

        when:
        lockService.releaseLock()

        then:
        !lockService.hasChangeLogLock()
        lockService.listLocks().length == 0
    }

    def "force release clears a held lock"() {
        given:
        lockService.acquireLock()

        when:
        lockService.forceReleaseLock()

        then:
        !lockService.hasChangeLogLock()
    }

    def "init creates the databasechangeloglock table"() {
        expect:
        tableExists("DATABASECHANGELOGLOCK")
    }

    private boolean tableExists(String name) {
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='PUBLIC' AND TABLE_NAME='" + name + "'")) {
            r.next()
            return r.getInt(1) > 0
        }
    }

    // ---- merged from PostgreSQLSessionLockCoverageTest.groovy ----


    def "lock id uses configured catalog, schema and table"() {
        given:
        def database = Mock(PostgresDatabase) {
            getLiquibaseSchemaName() >> "schema"
            getLiquibaseCatalogName() >> "cat"
            getDatabaseChangeLogLockTableName() >> "LOCK"
        }
        def service = new PostgreSQLSessionLockService()
        service.setDatabase(database)
        def method = PostgreSQLSessionLockService.getDeclaredMethod("getChangeLogLockId")
        method.setAccessible(true)

        when:
        def id = (int[]) method.invoke(service)

        then:
        id.length == 2
        id[0] == "LOCK".hashCode()
        id[1] == "cat.schema".hashCode()
    }

    def "lock id falls back to the schema without a catalog"() {
        given:
        def database = Mock(PostgresDatabase) {
            getLiquibaseSchemaName() >> "schema"
            getLiquibaseCatalogName() >> null
            getDatabaseChangeLogLockTableName() >> "LOCK"
        }
        def service = new PostgreSQLSessionLockService()
        service.setDatabase(database)
        def method = PostgreSQLSessionLockService.getDeclaredMethod("getChangeLogLockId")
        method.setAccessible(true)

        when:
        def id = (int[]) method.invoke(service)

        then:
        id[1] == "schema".hashCode()
    }

    def "session lock support depends on postgres version and configuration"() {
        given:
        def database = Mock(PostgresDatabase) {
            getDatabaseMajorVersion() >> 10
            getDatabaseMinorVersion() >> 0
            supportsAdvisoryLocks() >> true
        }
        def service = new PostgreSQLSessionLockService()

        when:
        def supported = Scope.child([(GlobalConfiguration.USE_SESSION_LOCK.getKey()): true], {
            service.supports(database)
        } as Scope.ScopedRunnerWithReturn<Boolean>)

        then:
        supported
        !service.supports(new H2Database())
    }

    def "lock holder description falls back to pid without a hostname"() {
        given:
        def resultSet = Mock(ResultSet) {
            getString("client_hostname") >> null
            getInt("pid") >> 42
        }
        def method = PostgreSQLSessionLockService.getDeclaredMethod("describeLockHolder", ResultSet)
        method.setAccessible(true)

        expect:
        method.invoke(null, resultSet) == "pid#42"
    }
}
