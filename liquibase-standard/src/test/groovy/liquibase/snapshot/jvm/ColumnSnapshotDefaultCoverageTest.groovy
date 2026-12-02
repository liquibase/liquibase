package liquibase.snapshot.jvm

import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.database.core.SybaseASADatabase
import liquibase.snapshot.CachedRow
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Table
import spock.lang.Specification

class ColumnSnapshotDefaultCoverageTest extends Specification {

    private Column column(String type = "VARCHAR(10)") {
        def column = new Column("c")
        column.setRelation(new Table("cat", "schema", "t"))
        column.setType(new DataType(type))
        return column
    }

    def "oracle virtual column defaults are wrapped as generated always"() {
        given:
        def row = new CachedRow([DATA_DEFAULT: "a + b", VIRTUAL_COLUMN: "YES"])
        def column = column()

        when:
        def value = new ColumnSnapshotGenerator().readDefaultValue(row, column, new OracleDatabase())

        then:
        value.toString().contains("GENERATED ALWAYS AS")
    }

    def "sybase current date defaults are normalized"() {
        given:
        def row = new CachedRow([COLUMN_DEF: "CURRENT DATE"])
        def column = column()

        when:
        def value = new ColumnSnapshotGenerator().readDefaultValue(row, column, new SybaseASADatabase())

        then:
        value.toString().contains("{fn CURDATE()}")
    }

    def "postgres auto-increment defaults are cleared"() {
        given:
        def column = column("serial")
        column.setAutoIncrementInformation(new Column.AutoIncrementInformation())
        def row = new CachedRow([COLUMN_DEF: "nextval('seq'::regclass)"])

        when:
        def value = new ColumnSnapshotGenerator().readDefaultValue(row, column, new PostgresDatabase())

        then:
        value == null
    }

    def "mssql null default becomes a database function"() {
        given:
        def row = new CachedRow([COLUMN_DEF: "(NULL)"])
        def column = column("int")

        when:
        def value = new ColumnSnapshotGenerator().readDefaultValue(row, column, new MSSQLDatabase())

        then:
        value instanceof liquibase.statement.DatabaseFunction
    }
}
