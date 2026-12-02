package liquibase.snapshot.jvm

import liquibase.database.core.SybaseASADatabase
import liquibase.snapshot.CachedRow
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Table
import spock.lang.Specification
import spock.lang.Unroll

class ColumnSnapshotSybaseCoverageTest extends Specification {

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
}
