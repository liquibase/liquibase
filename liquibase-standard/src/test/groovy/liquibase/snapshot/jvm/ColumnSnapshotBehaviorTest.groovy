package liquibase.snapshot.jvm

import java.sql.Types
import liquibase.database.core.AbstractDb2Database
import liquibase.database.core.FirebirdDatabase
import liquibase.database.core.H2Database
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.database.core.SybaseASADatabase
import liquibase.snapshot.CachedRow
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Table
import liquibase.util.SqlUtil
import spock.lang.Specification
import spock.lang.Unroll

class ColumnSnapshotBehaviorTest extends Specification {

    // ---- merged from ColumnSnapshotGeneratorOracleTypeBugFixRegressionTest.groovy ----



    // ---- merged from ColumnSnapshotGeneratorSybaseBugFixRegressionTest.groovy ----


    def "sybase non-string defaults are handled without a cast error"() {
        given:
        def column = new Column("c")
        column.setRelation(new Table("cat", "schema", "t"))
        column.setType(new DataType("INT"))
        def row = new CachedRow([COLUMN_DEF: 42])

        when:
        def value = new ColumnSnapshotGenerator().readDefaultValue(row, column, new SybaseASADatabase())

        then:
        value == 42
    }

    // ---- merged from ColumnSnapshotGeneratorFirebirdBugFixRegressionTest.groovy ----


    @Unroll
    def "firebird blob subtype #typeName is normalized to #expected"() {
        given:
        def column = new Column("c")
        column.setRelation(new Table("cat", "schema", "t"))
        column.setType(new DataType("BLOB"))
        def row = new CachedRow([TYPE_NAME: typeName, DATA_TYPE: Types.BLOB])

        when:
        def result = new ColumnSnapshotGenerator().readDataType(row, column, new FirebirdDatabase())

        then:
        result.typeName == expected

        where:
        typeName          | expected
        "BLOB SUB_TYPE 0" | "BLOB"
        "blob sub_type 0" | "BLOB"
        "BLOB SUB_TYPE 1" | "CLOB"
    }

    // ---- merged from ColumnSnapshotSybaseCoverageTest.groovy ----


    private Column column() {
        def column = new Column("c")
        column.setRelation(new Table("cat", "schema", "t"))
        column.setType(new DataType("VARCHAR(20)"))
        return column
    }

    @Unroll
    def "sybase '#input' is normalized to '#expected'"() {
        given:
        def row = new CachedRow([COLUMN_DEF: input])

        when:
        def value = new ColumnSnapshotGenerator().readDefaultValue(row, column(), new SybaseASADatabase())

        then:
        value.toString().contains(expected)

        where:
        input              | expected
        "CURRENT DATE"     | "{fn CURDATE()}"
        "CURRENT TIME"     | "{fn CURTIME()}"
        "CURRENT TIMESTAMP"| "{fn NOW()}"
        "CURRENT USER"     | "{fn USER()}"
    }

    def "sybase generated columns are wrapped in compute"() {
        given:
        def row = new CachedRow([COLUMN_DEF: "a + b", IS_GENERATEDCOLUMN: "YES"])

        when:
        def value = new ColumnSnapshotGenerator().readDefaultValue(row, column(), new SybaseASADatabase())

        then:
        value.toString().startsWith("COMPUTE (")
    }

    // ---- merged from ColumnDefaultNullTypeCoverageTest.groovy ----







    // ---- merged from ColumnSnapshotDataTypeCoverageTest.groovy ----


    private Column column__2(String type = "int") {
        def column = new Column("c")
        column.setRelation(new Table("cat", "schema", "t"))
        column.setType(new DataType(type))
        return column
    }

    def "mysql json bypasses type size handling"() {
        given:
        def row = new CachedRow([TYPE_NAME: "JSON", DATA_TYPE: Types.VARCHAR])

        when:
        def type = new ColumnSnapshotGenerator().readDataType(row, column__2(), new MySQLDatabase())

        then:
        type.typeName == "JSON"
    }

    def "postgres array type names are normalized"() {
        given:
        def row = new CachedRow([TYPE_NAME: "_int4", DATA_TYPE: Types.ARRAY])

        when:
        def type = new ColumnSnapshotGenerator().readDataType(row, column__2(), new PostgresDatabase())

        then:
        type.typeName == "int4[]"
    }

    def "db2 timestamp without fractional digits becomes date"() {
        given:
        def row = new CachedRow([TYPE_NAME: "TIMESTAMP", DATA_TYPE: Types.TIMESTAMP, DECIMAL_DIGITS: null])

        when:
        def type = new ColumnSnapshotGenerator().readDataType(row, column__2(), new liquibase.database.core.DB2Database())

        then:
        type.typeName == "DATE"
    }

    def "sybase long binary ignores its oversized column size"() {
        given:
        def row = new CachedRow([TYPE_NAME: "LONG BINARY", DATA_TYPE: Types.LONGVARBINARY, COLUMN_SIZE: Integer.MAX_VALUE])

        when:
        def type = new ColumnSnapshotGenerator().readDataType(row, column__2("LONG BINARY"), new SybaseASADatabase())

        then:
        type.columnSize == null
    }
}
