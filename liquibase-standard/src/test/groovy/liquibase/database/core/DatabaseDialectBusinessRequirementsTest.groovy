package liquibase.database.core

import liquibase.structure.core.Column
import liquibase.structure.core.Table
import spock.lang.Specification
import spock.lang.Unroll

class DatabaseDialectBusinessRequirementsTest extends Specification {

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

    def "mssql exposes identity, concat and system-object contracts"() {
        given:
        def mssql = new MSSQLDatabase()

        expect:
        mssql.defaultPort == 1433
        mssql.supportsSequences()
        mssql.supportsTablespaces()
        mssql.supportsCatalogInObjectName(Table.class)
        mssql.getConcatSql("a", "b").contains("a")
        mssql.isSystemObject(new Table(null, "sys", "objects"))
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
}
