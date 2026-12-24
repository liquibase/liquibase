package liquibase.datatype.core

import liquibase.database.MockDatabaseConnection
import liquibase.database.core.H2Database
import liquibase.database.core.InformixDatabase
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.datatype.DataTypeFactory
import spock.lang.Specification
import spock.lang.Unroll

/**
 * Regression tests for the defects found while decomposing the data-type
 * execution paths.  Each feature fails on the parent commit and passes with
 * the fixes from the same commit.
 */
class DatatypeBugFixRegressionTest extends Specification {

    def "blob string values are escaped"() {
        expect:
        new BlobType().objectToSql("O'Reilly", new H2Database()) == "'O''Reilly'"
    }

    def "blob defaults with apostrophes replay with exactly one escape"() {
        given: "a snapshot default as the database reports it, already SQL-escaped"
        def database = new H2Database()

        when: "the snapshot value is parsed"
        def parsed = liquibase.util.SqlUtil.parseValue(database, "'O''Reilly'", new liquibase.structure.core.DataType("blob"))

        then: "the in-memory value is the raw string"
        parsed == "O'Reilly"

        when: "a generated changelog stores the value"
        def column = new liquibase.structure.core.Column(liquibase.structure.core.Table.class, null, null, "docs", "payload")
        column.setType(new liquibase.structure.core.DataType("blob"))
        column.setDefaultValue(parsed)
        def columnConfig = new liquibase.change.ColumnConfig()
        liquibase.diff.output.changelog.core.MissingTableChangeGenerator.setDefaultValue(columnConfig, column, database)

        then: "the raw value is stored, so replay escapes it exactly once"
        columnConfig.getDefaultValue() == "O'Reilly"
        new BlobType().objectToSql(columnConfig.getDefaultValue(), database) == "'O''Reilly'"
    }

    @Unroll
    def "non numeric #dataType precision does not crash on #database"() {
        when:
        def type = DataTypeFactory.getInstance().fromDescription(definition, database)
        def result = type.toDatabaseDataType(database).toString()

        then:
        noExceptionThrown()
        result == expected

        where:
        dataType    | definition         | database                 | expected
        "int"       | "int(abc)"         | new H2Database()         | "INT(abc)"
        "varchar"   | "varchar(abc)"     | new InformixDatabase()   | "VARCHAR(abc)"
        "time"      | "time(abc)"        | new MSSQLDatabase()      | "time(abc)"
        "time"      | "time(3)"          | new PostgresDatabase()   | "time(3) WITHOUT TIME ZONE"
        "time"      | "time(3)"          | mysql564()               | "time(3)"
        "datetime"  | "datetime(3)"      | mysql564()               | "datetime(3)"
        "timestamp" | "timestamp(3)"     | new MSSQLDatabase()      | "datetime2(3)"
    }

    def "unknown mssql datetimeoffset without a raw definition does not crash"() {
        given:
        def type = new UnknownType("datetimeoffset")
        type.addParameter(7)

        when:
        def result = type.toDatabaseDataType(new MSSQLDatabase()).toString()

        then:
        noExceptionThrown()
        result == "datetimeoffset(7)"
    }

    @Unroll
    def "unknown type objectToSql preserves null semantics for #value"() {
        expect:
        new UnknownType("custom").objectToSql(value, new H2Database()) == null

        where:
        value << [null, "null", "NULL"]
    }

    @Unroll
    def "b-quoted boolean literals are converted for #value"() {
        expect:
        new BooleanType().objectToSql(value, new H2Database()) == expected

        where:
        value   | expected
        "b'1'"  | "TRUE"
        "b'0'"  | "FALSE"
    }

    def "postgres b-quoted literals stay bit literals for BIT columns"() {
        expect:
        new BooleanType().objectToSql("b'1'", new liquibase.database.core.PostgresDatabase()) == 'b\'1\'::"bit"'
        new BooleanType().objectToSql("b'0'", new liquibase.database.core.PostgresDatabase()) == 'b\'0\'::"bit"'
    }

    def "h2 int with a leading plus keeps its precision mapping"() {
        expect:
        DataTypeFactory.getInstance().fromDescription("int(+3)", new H2Database())
                .toDatabaseDataType(new H2Database()).toString() == "TINYINT"
    }

    @Unroll
    def "timestamp precision above the database maximum is rejected on #label"() {
        when:
        DataTypeFactory.getInstance().fromDescription("timestamp(12)", database).toDatabaseDataType(database)

        then:
        thrown(liquibase.exception.DatabaseIncapableOfOperation)

        where:
        label      | database
        "H2"       | new H2Database()
        "postgres" | new liquibase.database.core.PostgresDatabase()
    }

    def "mysql timestamp precision above the database maximum is clamped"() {
        expect:
        DataTypeFactory.getInstance().fromDescription("timestamp(12)", new MySQLDatabase())
                .toDatabaseDataType(new MySQLDatabase()).toString() == "timestamp(6)"
    }

    def "timestamp precision above the database maximum is clamped on mysql and db2"() {
        given:
        def type = new TimestampType()
        type.addParameter(12)

        expect:
        type.toDatabaseDataType(new MySQLDatabase()).toString() == "timestamp(6)"
        type.toDatabaseDataType(new liquibase.database.core.DB2Database()).toString() == "timestamp(12)"
    }

    @Unroll
    def "h2 int precision #precision is normalised to #expected"() {
        expect:
        DataTypeFactory.getInstance().fromDescription("int($precision)", new H2Database())
                .toDatabaseDataType(new H2Database()).toString() == expected

        where:
        precision | expected
        0         | "INTEGER"
        -1        | "INTEGER"
    }

    def "db2 timestamp precision is clamped to the database maximum"() {
        expect:
        DataTypeFactory.getInstance().fromDescription("timestamp(13)", new liquibase.database.core.DB2Database())
                .toDatabaseDataType(new liquibase.database.core.DB2Database()).toString() == "timestamp(12)"
        DataTypeFactory.getInstance().fromDescription("timestamp(12)", new liquibase.database.core.DB2Database())
                .toDatabaseDataType(new liquibase.database.core.DB2Database()).toString() == "timestamp(12)"
    }

    def "mssql signed timestamp precision above seven is normalized"() {
        expect:
        DataTypeFactory.getInstance().fromDescription("timestamp(+8)", new MSSQLDatabase())
                .toDatabaseDataType(new MSSQLDatabase()).toString() == "datetime2"
    }

    def "timestamp comments keep their current_timestamp text"() {
        given:
        def database = new MySQLDatabase()
        def type = new TimestampType()
        type.finishInitialization("timestamp(12) COMMENT 'CURRENT_TIMESTAMP(12)'")
        type.addParameter(12)

        expect:
        type.toDatabaseDataType(database).toString() == "timestamp(6) COMMENT 'CURRENT_TIMESTAMP(12)'"
    }

    @Unroll
    def "signed mysql precision #definition is clamped"() {
        given:
        def database = new MySQLDatabase()

        expect:
        DataTypeFactory.getInstance().fromDescription(definition, database)
                .toDatabaseDataType(database).toString() == expected

        where:
        definition    | expected
        "datetime(+12)" | "datetime(6)"
        "time(+7)"      | "time"
    }

    def "mysql native timestamp attributes use the clamped precision"() {
        given:
        def database = new MySQLDatabase()
        def type = DataTypeFactory.getInstance().fromDescription("timestamp(12) DEFAULT CURRENT_TIMESTAMP(12)", database)

        expect:
        type.toDatabaseDataType(database).toString() == "timestamp(6) DEFAULT CURRENT_TIMESTAMP(6)"
    }

    def "mysql native timestamp definition with leading whitespace is clamped"() {
        given:
        def database = new MySQLDatabase()
        def type = new TimestampType()
        type.finishInitialization(" timestamp(12) DEFAULT CURRENT_TIMESTAMP(12)")
        type.addParameter(12)

        expect:
        type.toDatabaseDataType(database).toString() == "timestamp(6) DEFAULT CURRENT_TIMESTAMP(6)"
    }

    def "mysql native timestamp precision with inner whitespace is clamped"() {
        given:
        def database = new MySQLDatabase()
        def type = new TimestampType()
        type.finishInitialization("timestamp( 12 ) DEFAULT CURRENT_TIMESTAMP(12)")
        type.addParameter(12)

        expect:
        type.toDatabaseDataType(database).toString() == "timestamp(6) DEFAULT CURRENT_TIMESTAMP(6)"
    }

    def "mysql native timestamp on update with extra spacing is clamped"() {
        given:
        def database = new MySQLDatabase()
        def type = new TimestampType()
        type.finishInitialization("timestamp(9) ON  UPDATE CURRENT_TIMESTAMP(9)")
        type.addParameter(9)

        expect:
        type.toDatabaseDataType(database).toString() == "timestamp(6) ON  UPDATE CURRENT_TIMESTAMP(6)"
    }

    def "mysql native timestamp comment containing a default expression is not rewritten"() {
        given:
        def database = new MySQLDatabase()
        def type = new TimestampType()
        type.finishInitialization("timestamp(9) COMMENT 'DEFAULT CURRENT_TIMESTAMP(9)'")
        type.addParameter(9)

        expect:
        type.toDatabaseDataType(database).toString() == "timestamp(6) COMMENT 'DEFAULT CURRENT_TIMESTAMP(9)'"
    }

    def "postgres two-parameter timestamp uses the second precision value"() {
        given:
        def type = new TimestampType()
        type.finishInitialization("timestamp")
        type.addParameter(19)
        type.addParameter(3)

        expect:
        type.toDatabaseDataType(new PostgresDatabase()).toString() == "TIMESTAMP(3) WITHOUT TIME ZONE"
    }

    def "mysql without fractional precision support drops the precision"() {
        given:
        def database = new MySQLDatabase()
        database.setConnection(new RegressionMySql55Connection())
        def type = DataTypeFactory.getInstance().fromDescription("timestamp(6)", database)

        expect:
        type.toDatabaseDataType(database).toString() == "timestamp"
    }

    def "quoted postgres timestamp alias keeps time zone semantics and rejects excessive precision"() {
        given:
        def type = new TimestampType()
        type.finishInitialization('"timestamptz"')
        type.addParameter(12)

        when:
        type.toDatabaseDataType(new liquibase.database.core.PostgresDatabase())

        then:
        thrown(liquibase.exception.DatabaseIncapableOfOperation)
    }

    @Unroll
    def "mysql native timestamp attributes keep valid precision and clamp excessive ones"() {
        given:
        def database = new MySQLDatabase()

        when:
        def type = DataTypeFactory.getInstance().fromDescription(definition, database)

        then:
        type.toDatabaseDataType(database).toString() == expected

        where:
        definition              | expected
        "timestamp(3) NULL"     | "timestamp(3) NULL"
        "timestamp(12) NULL"    | "timestamp(6) NULL"
    }

    def "mysql signed excessive precision is clamped"() {
        given:
        def database = mysql564()

        expect:
        DataTypeFactory.getInstance().fromDescription("timestamp(+12)", database)
                .toDatabaseDataType(database).toString() == "timestamp(6)"
    }

    def "db2 signed excessive precision is clamped"() {
        given:
        def database = new liquibase.database.core.DB2Database()

        expect:
        DataTypeFactory.getInstance().fromDescription("timestamp(+13)", database)
                .toDatabaseDataType(database).toString() == "timestamp(12)"
    }

    def "single-quoted postgres timestamp alias keeps time zone semantics"() {
        given:
        def database = new liquibase.database.core.PostgresDatabase()

        expect:
        DataTypeFactory.getInstance().fromDescription("'timestamptz'", database)
                .toDatabaseDataType(database).toString() == "TIMESTAMP WITH TIME ZONE"
    }

    private static MySQLDatabase mysql564() {
        def database = new MySQLDatabase()
        database.setConnection(new RegressionMySql564Connection())
        return database
    }
}

class RegressionMySql564Connection extends MockDatabaseConnection {

    @Override
    String getDatabaseProductVersion() {
        return "5.6.4"
    }

    @Override
    int getDatabaseMajorVersion() {
        return 5
    }

    @Override
    int getDatabaseMinorVersion() {
        return 6
    }
}

class RegressionMySql55Connection extends MockDatabaseConnection {

    @Override
    String getDatabaseProductVersion() {
        return "5.5.0"
    }

    @Override
    int getDatabaseMajorVersion() {
        return 5
    }

    @Override
    int getDatabaseMinorVersion() {
        return 5
    }
}
