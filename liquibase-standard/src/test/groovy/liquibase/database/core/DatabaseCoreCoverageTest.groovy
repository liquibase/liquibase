package liquibase.database.core

import liquibase.database.MockDatabaseConnection
import liquibase.structure.core.Index
import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import liquibase.structure.core.Sequence
import spock.lang.Specification
import spock.lang.Unroll

class DatabaseCoreCoverageTest extends Specification {

    @Unroll
    def "oracle primary key name is truncated to the identifier limit for #length chars"() {
        given:
        def database = new OracleDatabase()
        def table = "t" * length

        when:
        def pk = database.generatePrimaryKeyName(table)

        then:
        pk.startsWith("PK_")
        pk.length() <= database.getIdentifierMaximumLength()

        where:
        length << [1, 10, 27, 28, 30, 50]
    }

    @Unroll
    def "postgres primary key name stays within the byte limit for #length chars"() {
        given:
        def database = new PostgresDatabase()

        when:
        def pk = database.generatePrimaryKeyName("t" * length)

        then:
        pk.endsWith("_pkey")
        pk.getBytes("UTF-8").length <= 64

        where:
        length << [1, 20, 60, 61, 62, 70]
    }

    def "mssql escapes table names with spaces and data type names"() {
        given:
        def database = new MSSQLDatabase()

        expect:
        database.escapeTableName(null, null, "a b") == "[a b]"
        database.escapeDataTypeName("int") == "int"
        database.escapeDataTypeName("dbo.int") == "dbo.int"
        database.unescapeDataTypeName("dbo.int") == "dbo.int"
    }

    def "h2 object names preserve the original case by default"() {
        given:
        def database = new H2Database()

        expect:
        database.correctObjectName("my_table", Table.class) == "MY_TABLE"
        database.correctObjectName("MyTable", Table.class) == "MYTABLE"
        database.correctObjectName(null, Table.class) == null
    }

    def "h2 schema names are lowercased when case preservation is off"() {
        given:
        def database = new H2Database()

        expect:
        database.correctObjectName("MySchema", Schema.class) == "MYSCHEMA"
    }

    def "h2 quotes reserved words and illegal identifiers"() {
        given:
        def database = new H2Database()

        expect:
        database.escapeObjectName("select", Table.class) == "\"SELECT\""
        database.escapeObjectName("has space", Table.class) == "\"HAS SPACE\""
        database.escapeObjectName("plain", Table.class) == "plain"
    }

    def "sybase does not support ddl in transaction"() {
        expect:
        !new SybaseDatabase().supportsDDLInTransaction()
    }

    def "cockroach rejects a non-jdbc connection"() {
        given:
        def database = new CockroachDatabase()
        def connection = new MockDatabaseConnection()

        expect:
        !database.isCorrectDatabaseImplementation(connection)
    }

    def "mssql sequence support depends on the server version"() {
        given:
        def database = new MSSQLDatabase()
        def connection = new MockDatabaseConnection().setDatabaseMajorVersion(version)
        database.setConnection(connection)

        expect:
        database.supports(Sequence.class) == expected

        where:
        version | expected
        10      | false
        11      | true
    }

    def "mssql system schema tables are system objects"() {
        given:
        def database = new MSSQLDatabase()
        def table = new Table("cat", "sys", "objects")

        expect:
        database.isSystemObject(table)
    }

    def "mssql indexes use the generic escaping path"() {
        given:
        def database = new MSSQLDatabase()

        expect:
        database.escapeObjectName("idx name", Index.class).contains("idx name")
    }

    def "postgres catalogs are never stored"() {
        given:
        def database = new PostgresDatabase()

        when:
        database.setDefaultCatalogName("catalog")

        then:
        database.getDefaultCatalogName() == null
    }

    @Unroll
    def "db2 fractional timestamp digits are #expected"() {
        expect:
        new DB2Database().getMaxFractionalDigitsForTimestamp() == expected

        where:
        expected << [12]
    }
}
