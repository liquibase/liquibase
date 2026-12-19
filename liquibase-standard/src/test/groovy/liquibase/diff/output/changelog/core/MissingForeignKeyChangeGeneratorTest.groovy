package liquibase.diff.output.changelog.core

import liquibase.CatalogAndSchema
import liquibase.change.core.AddForeignKeyConstraintChange
import liquibase.database.core.H2Database
import liquibase.diff.compare.CompareControl
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Column
import liquibase.structure.core.ForeignKey
import liquibase.structure.core.Table
import spock.lang.Specification

/** Destination handling for foreign keys emitted together with missing tables. */
class MissingForeignKeyChangeGeneratorTest extends Specification {

    def "a missing foreign key keeps the resolved destination even when it equals the reference default"() {
        given: "The reference default is S, the comparison default is C, and R maps to S"
        def referenceDatabase = new H2Database()
        referenceDatabase.setDefaultSchemaName("S")
        def comparisonDatabase = new H2Database()
        comparisonDatabase.setDefaultSchemaName("C")
        def mappings = [
                new CompareControl.SchemaComparison(new CatalogAndSchema(null, "R"), new CatalogAndSchema(null, "S")),
                new CompareControl.SchemaComparison(new CatalogAndSchema(null, "C"), new CatalogAndSchema(null, "C"))
        ] as CompareControl.SchemaComparison[]
        def control = new DiffOutputControl(false, false, false, mappings)
        control.setQualifyNonDefaultIndexes(true, true)
        def fk = new ForeignKey().setName("fk_child")
        fk.setPrimaryKeyTable(new Table(null, "R", "parent"))
        fk.addPrimaryKeyColumn(new Column("id"))
        fk.setForeignKeyTable(new Table(null, "C", "child"))
        fk.addForeignKeyColumn(new Column("parent_id"))

        when:
        def changes = new MissingForeignKeyChangeGenerator()
                .fixMissing(fk, control, referenceDatabase, comparisonDatabase, null)

        then: "S is qualified because it is not the comparison default, while C stays implicit"
        def change = (AddForeignKeyConstraintChange) changes[0]
        change.referencedTableSchemaName == "S"
        change.baseTableSchemaName == null
    }
}
