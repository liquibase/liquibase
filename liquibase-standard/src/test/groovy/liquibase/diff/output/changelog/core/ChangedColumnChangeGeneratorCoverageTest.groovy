package liquibase.diff.output.changelog.core

import liquibase.change.core.AddAutoIncrementChange
import liquibase.change.core.AddDefaultValueChange
import liquibase.change.core.AddNotNullConstraintChange
import liquibase.change.core.DropDefaultValueChange
import liquibase.change.core.DropNotNullConstraintChange
import liquibase.change.core.ModifyDataTypeChange
import liquibase.change.core.SetColumnRemarksChange
import liquibase.database.Database
import liquibase.database.core.MockDatabase
import liquibase.database.core.OracleDatabase
import liquibase.diff.ObjectDifferences
import liquibase.diff.compare.CompareControl
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import liquibase.structure.core.View
import spock.lang.Specification
import spock.lang.Unroll

class ChangedColumnChangeGeneratorCoverageTest extends Specification {

    private Column column(String type = "varchar(10)") {
        def table = new Table("catalog", "schema", "t")
        table.setSnapshotId("snapshot")
        def column = new Column("col")
        column.setRelation(table)
        column.setType(new DataType(type))
        return column
    }

    private ObjectDifferences differences() {
        return new ObjectDifferences(new CompareControl())
    }

    @Unroll
    def "nullable #reference creates #expected"() {
        given:
        def column = column()
        def differences = differences().addDifference("nullable", reference, !reference)
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleNullableDifferences(column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.size() == 1
        expected.isInstance(changes[0])

        where:
        reference | expected
        true      | DropNotNullConstraintChange
        false     | AddNotNullConstraintChange
    }

    def "auto increment reference value creates an add-auto-increment change"() {
        given:
        def column = column("int")
        def differences = differences().addDifference("autoIncrementInformation", new Column.AutoIncrementInformation(), null)
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleAutoIncrementDifferences(column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.size() == 1
        changes[0] instanceof AddAutoIncrementChange
    }

    def "dropped auto increment produces no change"() {
        given:
        def column = column("int")
        def differences = differences().addDifference("autoIncrementInformation", null, new Column.AutoIncrementInformation())
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleAutoIncrementDifferences(column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.isEmpty()
    }

    def "type difference creates modify-data-type"() {
        given:
        def column = column("varchar(20)")
        def differences = differences().addDifference("type", new DataType("varchar(20)"), new DataType("varchar(10)"))
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleTypeDifferences(column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.size() == 1
        changes[0] instanceof ModifyDataTypeChange
    }

    def "oracle clob conversion expands into a multi-step change list"() {
        given:
        def column = column("varchar(20)")
        def differences = differences().addDifference("type", new DataType("clob"), new DataType("varchar(20)"))
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleTypeDifferences(column, differences, new DiffOutputControl(), changes, new OracleDatabase(), new OracleDatabase())

        then:
        changes.size() == 5
        changes.any { it instanceof liquibase.change.core.OutputChange }
        changes.any { it instanceof liquibase.change.core.AddColumnChange }
        changes.any { it instanceof liquibase.change.core.RawSQLChange }
    }

    @Unroll
    def "default #reference creates #expected"() {
        given:
        def column = column(type)
        def differences = differences().addDifference("defaultValue", reference, "other")
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleDefaultValueDifferences(column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.size() == 1
        expected.isInstance(changes[0])

        where:
        reference        | type      | expected
        null             | "varchar(10)" | DropDefaultValueChange
        "text"           | "varchar(10)" | AddDefaultValueChange
        42               | "int"         | AddDefaultValueChange
        new Date()       | "timestamp"   | AddDefaultValueChange
        true             | "boolean"     | AddDefaultValueChange
        "true"           | "boolean"     | AddDefaultValueChange
    }

    def "remarks difference creates set-column-remarks"() {
        given:
        def column = column()
        column.setRemarks("new remarks")
        def differences = differences().addDifference("remarks", "new remarks", "old remarks")

        when:
        def changes = new ChangedColumnChangeGenerator().fixChanged(column, differences, new DiffOutputControl(), new MockDatabase(), new MockDatabase(), null)

        then:
        changes.size() == 1
        changes[0] instanceof SetColumnRemarksChange
    }

    def "view columns and columns without a snapshot are skipped"() {
        given:
        def view = new View()
        def columnInView = column()
        columnInView.setRelation(view)
        def noSnapshotTable = new Table("catalog", "schema", "t")
        def noSnapshot = new Column("col")
        noSnapshot.setRelation(noSnapshotTable)
        noSnapshot.setType(new DataType("varchar(10)"))

        expect:
        new ChangedColumnChangeGenerator().fixChanged(columnInView, differences(), new DiffOutputControl(), new MockDatabase(), new MockDatabase(), null) == null
        new ChangedColumnChangeGenerator().fixChanged(noSnapshot, differences(), new DiffOutputControl(), new MockDatabase(), new MockDatabase(), null) == null
    }
}
