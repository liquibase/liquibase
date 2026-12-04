package liquibase.diff.output.changelog.core

import liquibase.change.core.AddDefaultValueChange
import liquibase.database.core.H2Database
import liquibase.database.core.MockDatabase
import liquibase.diff.ObjectDifferences
import liquibase.diff.compare.CompareControl
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import spock.lang.Specification

class ChangedColumnChangeGeneratorBugFixRegressionTest extends Specification {

    def "boolean default value from a string is preserved"() {
        given:
        def table = new Table("catalog", "schema", "t")
        table.setSnapshotId("snapshot")
        def column = new Column("flag")
        column.setRelation(table)
        column.setType(new DataType("boolean"))
        def differences = new ObjectDifferences(new CompareControl())
        differences.addDifference("defaultValue", "true", "false")
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleDefaultValueDifferences(
                column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.size() == 1
        def change = (AddDefaultValueChange) changes[0]
        change.defaultValueBoolean == true
        !change.validate(new H2Database()).hasErrors()
    }
}
