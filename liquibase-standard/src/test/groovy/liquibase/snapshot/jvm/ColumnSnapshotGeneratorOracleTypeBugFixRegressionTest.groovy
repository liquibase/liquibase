package liquibase.snapshot.jvm

import liquibase.database.core.OracleDatabase
import liquibase.snapshot.CachedRow
import liquibase.structure.core.Column
import liquibase.structure.core.Table
import spock.lang.Specification

class ColumnSnapshotGeneratorOracleTypeBugFixRegressionTest extends Specification {

    def "oracle default parsing tolerates a column without type metadata"() {
        given:
        def column = new Column("c")
        column.setRelation(new Table("cat", "schema", "t"))
        def row = new CachedRow([DATA_DEFAULT: "ABC"])

        when:
        def value = new ColumnSnapshotGenerator().readDefaultValue(row, column, new OracleDatabase())

        then:
        value != null
    }
}
