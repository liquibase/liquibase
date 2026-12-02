package liquibase.lockservice

import liquibase.database.core.PostgresDatabase
import liquibase.exception.LockException
import spock.lang.Specification

class PostgreSQLSessionLockServiceBugFixRegressionTest extends Specification {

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
}
