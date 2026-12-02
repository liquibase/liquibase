package liquibase.lockservice

import liquibase.GlobalConfiguration
import liquibase.Scope
import liquibase.database.core.H2Database
import liquibase.database.core.PostgresDatabase
import spock.lang.Specification

import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException

class PostgreSQLSessionLockCoverageTest extends Specification {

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
