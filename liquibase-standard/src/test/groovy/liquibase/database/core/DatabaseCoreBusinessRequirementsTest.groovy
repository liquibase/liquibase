package liquibase.database.core

import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.resource.ClassLoaderResourceAccessor
import liquibase.structure.core.Schema
import spock.lang.Specification
import spock.lang.Unroll

class DatabaseCoreBusinessRequirementsTest extends Specification {

    def "H2 database exposes its feature contract"() {
        given:
        def database = new H2Database()

        expect:
        database.shortName == "h2"
        database.supportsSchemas()
        database.supportsCatalogs()
        database.escapeObjectName("select", liquibase.structure.core.Column.class).contains('"')
        database.escapeTableName(null, "PUBLIC", "select") == 'PUBLIC."SELECT"'
    }

    def "DatabaseFactory opens an H2 JDBC URL as H2Database"() {
        when:
        def database = DatabaseFactory.getInstance().openDatabase(
                "jdbc:h2:mem:factory-${UUID.randomUUID()};DB_CLOSE_DELAY=-1", "sa", "",
                null, null, null, null, new ClassLoaderResourceAccessor())

        then:
        database instanceof H2Database
        database.shortName == "h2"

        cleanup:
        database.close()
    }

    def "real H2 connection reports product and schema metadata"() {
        given:
        def url = "jdbc:h2:mem:metadata-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        def database = DatabaseFactory.getInstance().openDatabase(url, "sa", "",
                null, null, null, null, new ClassLoaderResourceAccessor())

        when:
        def product = database.getDatabaseProductName()
        def schema = database.defaultSchemaName
        def supportsSchema = database.supports(Schema.class)

        then:
        product.toUpperCase().contains("H2")
        schema != null
        supportsSchema

        cleanup:
        database.close()
    }

    @Unroll
    def "dialect #database.shortName exposes stable feature flags"() {
        expect:
        database.shortName == expectedShortName
        database.supportsCatalogs() == supportsCatalogs
        database.supportsSchemas() == supportsSchemas

        where:
        database                    | expectedShortName | supportsCatalogs | supportsSchemas
        new H2Database()            | "h2"              | true             | true
        new PostgresDatabase()      | "postgresql"      | true             | true
        new MySQLDatabase()         | "mysql"           | true             | false
        new MSSQLDatabase()         | "mssql"           | true             | true
        new OracleDatabase()        | "oracle"          | true             | false
    }
}
