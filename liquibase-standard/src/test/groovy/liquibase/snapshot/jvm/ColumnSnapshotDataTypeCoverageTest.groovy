package liquibase.snapshot.jvm

import liquibase.database.core.AbstractDb2Database
import liquibase.database.core.FirebirdDatabase
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.database.core.SybaseASADatabase
import liquibase.snapshot.CachedRow
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Table
import spock.lang.Specification

import java.sql.Types

class ColumnSnapshotDataTypeCoverageTest extends Specification {

    private Column column(String type = "int") {
        def column = new Column("c")
        column.setRelation(new Table("cat", "schema", "t"))
        column.setType(new DataType(type))
        return column
    }

    def "mysql json bypasses type size handling"() {
        given:
        def row = new CachedRow([TYPE_NAME: "JSON", DATA_TYPE: Types.VARCHAR])

        when:
        def type = new ColumnSnapshotGenerator().readDataType(row, column(), new MySQLDatabase())

        then:
        type.typeName == "JSON"
    }

    def "postgres array type names are normalized"() {
        given:
        def row = new CachedRow([TYPE_NAME: "_int4", DATA_TYPE: Types.ARRAY])

        when:
        def type = new ColumnSnapshotGenerator().readDataType(row, column(), new PostgresDatabase())

        then:
        type.typeName == "int4[]"
    }

    def "db2 timestamp without fractional digits becomes date"() {
        given:
        def row = new CachedRow([TYPE_NAME: "TIMESTAMP", DATA_TYPE: Types.TIMESTAMP, DECIMAL_DIGITS: null])

        when:
        def type = new ColumnSnapshotGenerator().readDataType(row, column(), new liquibase.database.core.DB2Database())

        then:
        type.typeName == "DATE"
    }

    def "sybase long binary ignores its oversized column size"() {
        given:
        def row = new CachedRow([TYPE_NAME: "LONG BINARY", DATA_TYPE: Types.LONGVARBINARY, COLUMN_SIZE: Integer.MAX_VALUE])

        when:
        def type = new ColumnSnapshotGenerator().readDataType(row, column("LONG BINARY"), new SybaseASADatabase())

        then:
        type.columnSize == null
    }
}
