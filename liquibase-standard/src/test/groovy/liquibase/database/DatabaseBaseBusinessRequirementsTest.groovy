package liquibase.database

import liquibase.database.core.H2Database
import liquibase.database.core.PostgresDatabase
import liquibase.exception.ValidationErrors
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification
import spock.lang.Unroll

class DatabaseBaseBusinessRequirementsTest extends Specification {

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

    def "database factory exposes implementations and resolves h2"() {
        when:
        def databases = DatabaseFactory.getInstance().getImplementedDatabases()
        def driver = DatabaseFactory.getInstance().findDefaultDriver("jdbc:h2:mem:factory")
        def database = DatabaseFactory.getInstance().openDatabase(
                "jdbc:h2:mem:factory-${UUID.randomUUID()};DB_CLOSE_DELAY=-1", "sa", "",
                null, null, null, null, new ClassLoaderResourceAccessor())

        then:
        !databases.isEmpty()
        databases.any { it.shortName == "h2" }
        driver == "org.h2.Driver"
        database instanceof H2Database
        database.defaultCatalogName != null
        database.defaultSchemaName != null
        database.supportsSchemas()
        database.supportsCatalogs()

        cleanup:
        database?.close()
    }
}
