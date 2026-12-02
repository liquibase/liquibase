package liquibase.database

import liquibase.exception.DatabaseException
import spock.lang.Specification

class DatabaseFactoryBugFixRegressionTest extends Specification {

    def "openConnection reports a null URL as a database exception"() {
        when:
        DatabaseFactory.getInstance().openConnection(null, "user", null, null,
                new Properties(), new liquibase.resource.ClassLoaderResourceAccessor())

        then:
        def error = thrown(DatabaseException)
        error.message.contains("URL is null")
    }
}
