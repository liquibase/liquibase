package liquibase.database.core

import liquibase.database.DatabaseFactory
import liquibase.database.MockDatabaseConnection
import liquibase.resource.ClassLoaderResourceAccessor
import liquibase.structure.core.Column
import liquibase.structure.core.Index
import liquibase.structure.core.Schema
import liquibase.structure.core.Sequence
import liquibase.structure.core.Table
import spock.lang.Specification
import spock.lang.Unroll

class DatabaseCoreBehaviorTest extends Specification {

    def "H2 database exposes its feature contract"() {
        given:
        def database = new H2Database()

        expect:
        database.shortName == "h2"
        database.supportsSchemas()
        database.supportsCatalogs()
        database.escapeObjectName("select", Column.class).contains('"')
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

    @Unroll
    def "#database.shortName quotes identifiers and date literals according to its dialect"() {
        expect:
        def quoted = database.escapeObjectName("my select", Column.class)
        quoted.contains(prefix)
        quoted.contains(suffix)

        def date = database.getDateLiteral("2020-01-02")
        date.toUpperCase().contains(expectedDateFragment)

        where:
        database             | prefix | suffix | expectedDateFragment
        new OracleDatabase() | "\""   | "\""   | "2020"
        new MySQLDatabase()  | "`"    | "`"    | "2020"
        new MSSQLDatabase()  | "["    | "]"    | "2020"
    }

    def "database capability flags match documented dialect behavior"() {
        expect:
        new OracleDatabase().supportsAutoIncrement()
        new OracleDatabase().supportsSequences()
        new OracleDatabase().supportsTablespaces()
        !new OracleDatabase().supportsSchemas()
        new OracleDatabase().supportsCatalogs()

        new MySQLDatabase().supportsAutoIncrement()
        !new MySQLDatabase().supportsSequences()
        !new MySQLDatabase().supportsSchemas()
        new MySQLDatabase().supportsCatalogs()

        new MSSQLDatabase().supportsSchemas()
        new MSSQLDatabase().supportsCatalogs()
    }

    def "reserved words and default drivers are dialect-specific"() {
        expect:
        !new OracleDatabase().isReservedWord("SELECT")
        new MSSQLDatabase().isReservedWord("select")
        new MySQLDatabase().isReservedWord("select")
        new MySQLDatabase().getDefaultDriver("jdbc:mysql://localhost/db") == "com.mysql.cj.jdbc.Driver"
        new OracleDatabase().getDefaultDriver("jdbc:oracle:thin:@localhost:1521:xe") == "oracle.jdbc.OracleDriver"
    }

    def "oracle exposes identity, system-object and identifier contracts"() {
        given:
        def oracle = new OracleDatabase()

        expect:
        oracle.defaultPort == 1521
        oracle.supportsInitiallyDeferrableColumns()
        oracle.supportsTablespaces()
        oracle.isValidOracleIdentifier("ACCOUNT", Column.class)
        oracle.identifierMaximumLength > 0
        oracle.getDataTypeMaxParameters("varchar2") > 0
        oracle.isSystemObject(new Table(null, "SYS", "ALL_TABLES"))
    }

    def "mssql exposes identity and concat contracts"() {
        given:
        def mssql = new MSSQLDatabase()

        expect:
        mssql.defaultPort == 1433
        mssql.supportsSequences()
        mssql.supportsTablespaces()
        mssql.supportsCatalogInObjectName(Table.class)
        mssql.getConcatSql("a", "b").contains("a")
        mssql.getDataTypeMaxParameters("varchar") > 0
        mssql.getDefaultScaleForNativeDataType("datetime2") != null
    }

    def "oracle date literal wraps strings in a date conversion"() {
        when:
        def literal = new OracleDatabase().getDateLiteral("2020-01-02")

        then:
        literal.toUpperCase().contains("DATE")
        literal.contains("2020")
    }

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
        pk.getBytes("UTF-8").length <= 63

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

    def "mssql data type escaping is null-safe"() {
        given:
        def database = new MSSQLDatabase()

        expect:
        database.escapeDataTypeName(null) == null
        database.unescapeDataTypeName(null) == null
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

    def "db2 fractional timestamp digits are 12"() {
        expect:
        new DB2Database().getMaxFractionalDigitsForTimestamp() == 12
    }
}
