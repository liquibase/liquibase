package liquibase.database

import liquibase.database.core.H2Database
import liquibase.database.core.PostgresDatabase
import liquibase.exception.DatabaseException
import liquibase.exception.ValidationErrors
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification
import spock.lang.Unroll

class DatabaseRootBehaviorTest extends Specification {

    def "database list matches dbms definitions"() {
        given:
        def h2 = new H2Database()
        def postgres = new PostgresDatabase()

        expect:
        DatabaseList.definitionMatches("h2", h2, false)
        !DatabaseList.definitionMatches("postgresql", h2, false)
        DatabaseList.definitionMatches("all", postgres, false)
        DatabaseList.definitionMatches("none", h2, false) == false
        DatabaseList.definitionMatches(["h2", "postgresql"], h2, false)
        !DatabaseList.definitionMatches(["mysql"], postgres, false)
    }

    @Unroll
    def "dbms definition parsing handles #definition"() {
        expect:
        DatabaseList.toDbmsSet(definition) == expected

        where:
        definition            | expected
        "h2"                  | ["h2"] as Set
        "h2, postgresql"      | ["h2", "postgresql"] as Set
        "H2"                  | ["h2"] as Set
        ""                    | null
    }

    def "dbms definition validation rejects unknown and malformed values"() {
        given:
        def valid = new ValidationErrors()
        def invalid = new ValidationErrors()

        when:
        DatabaseList.validateDefinitions("h2, postgresql", valid)
        DatabaseList.validateDefinitions("unknown-dbms", invalid)

        then:
        !valid.hasErrors()
        invalid.hasErrors()
    }

    @Unroll
    def "definition matches #definition against #shortName with #emptyDefault"() {
        expect:
        DatabaseList.definitionMatches(definition, shortName, emptyDefault) == expected

        where:
        definition | shortName | emptyDefault | expected
        null       | "h2"      | true         | true
        null       | "h2"      | false        | false
        ""         | "h2"      | false        | false
        "h2"       | "h2"      | false        | true
        "!h2"      | "h2"      | false        | false
    }

    def "database factory exposes registered implementations"() {
        given:
        def factory = DatabaseFactory.getInstance()

        expect:
        factory.implementedDatabases != null
        factory.implementedDatabases.any { it.shortName == "h2" }
        factory.getDatabase("h2") != null
        factory.getDatabase("missing") == null
        factory.findDefaultDriver("jdbc:h2:mem:factory") == "org.h2.Driver"
    }

    def "database factory resolves an h2 url"() {
        when:
        def database = DatabaseFactory.getInstance().openDatabase(
                "jdbc:h2:mem:factory-${UUID.randomUUID()};DB_CLOSE_DELAY=-1", "sa", "",
                null, null, null, null, new ClassLoaderResourceAccessor())

        then:
        database instanceof H2Database
        database.defaultCatalogName != null
        database.defaultSchemaName != null
        database.supportsSchemas()
        database.supportsCatalogs()

        cleanup:
        database?.close()
    }

    def "openConnection reports a null URL as a database exception"() {
        when:
        DatabaseFactory.getInstance().openConnection(null, "user", null, null,
                new Properties(), new ClassLoaderResourceAccessor())

        then:
        def error = thrown(DatabaseException)
        error.message.contains("URL is null")
    }

    def "offline connection exposes its url and connection state"() {
        given:
        def connection = new OfflineConnection("offline:postgresql", new ClassLoaderResourceAccessor())

        expect:
        connection.url.contains("offline:postgresql")
        !connection.autoCommit
        connection.connectionUserName == null
    }
}
