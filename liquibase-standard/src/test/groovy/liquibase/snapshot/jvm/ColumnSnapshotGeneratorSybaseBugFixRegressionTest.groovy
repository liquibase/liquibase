package liquibase.snapshot.jvm

import liquibase.database.core.SybaseASADatabase
import liquibase.snapshot.CachedRow
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Table
import spock.lang.Specification

class ColumnSnapshotGeneratorSybaseBugFixRegressionTest extends Specification {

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
}
