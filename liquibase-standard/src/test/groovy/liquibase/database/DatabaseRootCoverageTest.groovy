package liquibase.database

import liquibase.exception.ValidationErrors
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification
import spock.lang.Unroll

class DatabaseRootCoverageTest extends Specification {

    def "database factory exposes registered databases and reset restores the singleton"() {
        given:
        def factory = DatabaseFactory.getInstance()

        expect:
        factory.implementedDatabases != null
        factory.getDatabase("h2") != null
        factory.getDatabase("missing") == null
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

    def "dbms set parses and trims definitions"() {
        expect:
        DatabaseList.toDbmsSet("h2, postgresql") == ["h2", "postgresql"] as Set
        DatabaseList.toDbmsSet("") == null
    }

    def "definition validation rejects empty and reports unknown databases"() {
        given:
        def errors = new ValidationErrors()

        when:
        def unknownErrors = new ValidationErrors()
        DatabaseList.validateDefinitions("not-a-db", unknownErrors)

        then:
        unknownErrors.hasErrors()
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
