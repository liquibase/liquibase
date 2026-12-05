package liquibase.lockservice

import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement

class LockServiceBusinessRequirementsTest extends Specification {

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
}
