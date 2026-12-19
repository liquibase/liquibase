package liquibase.diff.output.changelog.core

import liquibase.CatalogAndSchema
import liquibase.change.core.AddPrimaryKeyChange
import liquibase.change.core.CreateIndexChange
import liquibase.change.core.DropIndexChange
import liquibase.change.core.DropPrimaryKeyChange
import liquibase.database.core.H2Database
import liquibase.database.core.OracleDatabase
import liquibase.diff.IndexTarget
import liquibase.diff.ObjectDifferences
import liquibase.diff.compare.CompareControl
import liquibase.diff.output.DiffOutputControl
import liquibase.diff.output.changelog.ChangeGeneratorFactory
import liquibase.structure.core.Column
import liquibase.structure.core.Index
import liquibase.structure.core.PrimaryKey
import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import spock.lang.Specification

/**
 * Tests for ChangedPrimaryKeyChangeGenerator to verify it correctly uses comparison object
 * names for drop statements when primary key names differ between databases.
 *
 * This addresses issue #7461.
 */
class ChangedPrimaryKeyChangeGeneratorTest extends Specification {

    def "changing a primary key handles its backing index (#name) but not a separate same-column index"() {
        given:
        def table = new Table(null, "public", "person")
        def backing = new Index(name).setRelation(table).addColumn(new Column("id"))
        def pk = new PrimaryKey().setTable(table).setName("pk").setBackingIndex(backing).addColumn(0, new Column("id"))
        table.setPrimaryKey(pk)
        def plain = new Index("idx").setRelation(table).addColumn(new Column("id"))
        def old = new Index("idx").setRelation(table).addColumn(new Column("old_id"))
        def differences = new ObjectDifferences(new CompareControl(), plain, old)
        differences.addDifference("columns", plain.columns, old.columns)
        def pkDifferences = new ObjectDifferences(new CompareControl(), pk, pk)
        pkDifferences.addDifference("columns", pk.columns, old.columns)
        def database = new H2Database()
        def output = new DiffOutputControl()
        def factory = ChangeGeneratorFactory.instance

        when:
        factory.fixChanged(pk, pkDifferences, output, database, database)
        def changes = factory.fixChanged(plain, differences, output, database, database)

        then:
        output.alreadyHandledChanged(backing, database)
        changes*.class == [DropIndexChange, CreateIndexChange]
        changes*.indexName == ["idx", "idx"]

        where:
        name << ["pk_idx", null]
    }

    def "fixChanged uses comparison object name for drop statement when PK names differ"() {
        given: "Two PrimaryKey objects with different constraint names"
        def referenceConstraintName = "PK_REFERENCE_NAME"
        def comparisonConstraintName = "PK_COMPARISON_NAME"

        // Reference PK (from reference database - desired state)
        def referencePk = new PrimaryKey()
        referencePk.setName(referenceConstraintName)
        referencePk.setTable(new Table(null, "public", "test_table"))
        referencePk.addColumn(0, new Column("id"))

        // Comparison PK (from target database - current state)
        def comparisonPk = new PrimaryKey()
        comparisonPk.setName(comparisonConstraintName)
        comparisonPk.setTable(new Table(null, "public", "test_table"))
        comparisonPk.addColumn(0, new Column("id"))

        and: "ObjectDifferences with both objects"
        def compareControl = new CompareControl()
        def differences = new ObjectDifferences(compareControl, referencePk, comparisonPk)
        differences.addDifference("name", referenceConstraintName, comparisonConstraintName)

        and: "Generator and databases"
        def generator = new ChangedPrimaryKeyChangeGenerator()
        def outputControl = new DiffOutputControl()
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when: "Generating changes"
        def changes = generator.fixChanged(referencePk, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then: "Should have 2 changes: drop and add"
        changes != null
        changes.length == 2

        and: "Drop statement uses COMPARISON database's constraint name (what exists in target DB)"
        changes[0] instanceof DropPrimaryKeyChange
        def dropChange = (DropPrimaryKeyChange) changes[0]
        dropChange.getConstraintName() == comparisonConstraintName

        and: "Add statement uses REFERENCE database's constraint name (desired state)"
        changes[1] instanceof AddPrimaryKeyChange
        def addChange = (AddPrimaryKeyChange) changes[1]
        addChange.getConstraintName() == referenceConstraintName
    }

    def "fixChanged fallbacks to reference object when comparison object is null for backward compatibility"() {
        given: "PrimaryKey with only reference object (old behavior)"
        def constraintName = "PK_TEST"

        def referencePk = new PrimaryKey()
        referencePk.setName(constraintName)
        referencePk.setTable(new Table(null, "public", "test_table"))
        referencePk.addColumn(0, new Column("id"))

        and: "ObjectDifferences with null comparison object (backward compatibility)"
        def compareControl = new CompareControl()
        def differences = new ObjectDifferences(compareControl)  // Old deprecated constructor
        differences.addDifference("someField", "oldValue", "newValue")

        and: "Generator and databases"
        def generator = new ChangedPrimaryKeyChangeGenerator()
        def outputControl = new DiffOutputControl()
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when: "Generating changes"
        def changes = generator.fixChanged(referencePk, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then: "Should fallback to reference object for both drop and add"
        changes != null
        changes.length == 2

        and: "Drop uses reference object name when comparison is null"
        changes[0] instanceof DropPrimaryKeyChange
        def dropChange = (DropPrimaryKeyChange) changes[0]
        dropChange.getConstraintName() == constraintName

        and: "Add uses reference object name"
        changes[1] instanceof AddPrimaryKeyChange
        def addChange = (AddPrimaryKeyChange) changes[1]
        addChange.getConstraintName() == constraintName
    }

    def "fixChanged respects catalog and schema settings from comparison object"() {
        given: "Two PrimaryKey objects with different names in different schemas"
        def referenceConstraintName = "PK_REF"
        def comparisonConstraintName = "PK_COMP"

        def referencePk = new PrimaryKey()
        referencePk.setName(referenceConstraintName)
        referencePk.setTable(new Table("ref_catalog", "ref_schema", "test_table"))
        referencePk.addColumn(0, new Column("id"))

        def comparisonPk = new PrimaryKey()
        comparisonPk.setName(comparisonConstraintName)
        comparisonPk.setTable(new Table("comp_catalog", "comp_schema", "test_table"))
        comparisonPk.addColumn(0, new Column("id"))

        and: "ObjectDifferences with both objects"
        def compareControl = new CompareControl()
        def differences = new ObjectDifferences(compareControl, referencePk, comparisonPk)
        differences.addDifference("name", referenceConstraintName, comparisonConstraintName)

        and: "Generator with catalog and schema inclusion"
        def generator = new ChangedPrimaryKeyChangeGenerator()
        def outputControl = new DiffOutputControl(true, true, false, null)
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when: "Generating changes"
        def changes = generator.fixChanged(referencePk, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then: "Drop uses comparison catalog and schema"
        changes != null
        changes.length == 2
        def dropChange = (DropPrimaryKeyChange) changes[0]
        dropChange.getCatalogName() == "comp_catalog"
        dropChange.getSchemaName() == "comp_schema"

        and: "Add uses reference catalog and schema"
        def addChange = (AddPrimaryKeyChange) changes[1]
        addChange.getCatalogName() == "ref_catalog"
        addChange.getSchemaName() == "ref_schema"
    }

    def "fixSchema keeps the comparison schema on the drop and maps the add"() {
        given: "PrimaryKey objects in different schemas"
        def referencePk = new PrimaryKey()
        referencePk.setName("PK_REF")
        referencePk.setTable(new Table("ref_catalog", "ref_schema", "test_table"))
        referencePk.addColumn(0, new Column("id"))

        def comparisonPk = new PrimaryKey()
        comparisonPk.setName("PK_TARGET")
        comparisonPk.setTable(new Table("comp_catalog", "comp_schema", "test_table"))
        comparisonPk.addColumn(0, new Column("id"))

        def differences = new ObjectDifferences(new CompareControl(), referencePk, comparisonPk)
        differences.addDifference("name", "PK_REF", "PK_TARGET")

        and: "A non-identity schema mapping"
        def schemaComparisons = [
                new CompareControl.SchemaComparison(
                        new CatalogAndSchema("ref_catalog", "ref_schema"),
                        new CatalogAndSchema("comp_catalog", "comp_schema"))
        ] as CompareControl.SchemaComparison[]
        def generator = new ChangedPrimaryKeyChangeGenerator()
        def outputControl = new DiffOutputControl(true, true, false, schemaComparisons)
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when:
        def changes = generator.fixChanged(referencePk, differences, outputControl, referenceDatabase, comparisonDatabase, null)
        def mappedChanges = generator.fixSchema(changes, schemaComparisons)

        then:
        ((DropPrimaryKeyChange) mappedChanges[0]).catalogName == "comp_catalog"
        ((DropPrimaryKeyChange) mappedChanges[0]).schemaName == "comp_schema"
        ((AddPrimaryKeyChange) mappedChanges[1]).catalogName == "comp_catalog"
        ((AddPrimaryKeyChange) mappedChanges[1]).schemaName == "comp_schema"
    }

    def "a missing primary key marks the destination it covers (#mappingPairs)"() {
        given:
        def oracle = new OracleDatabase()
        def table = new Table(null, mappingPairs[0][0], "person")
        def backing = new Index("pk_idx").setRelation(table).addColumn(new Column("id"))
        def pk = new PrimaryKey().setTable(table).setName("pk").setBackingIndex(backing).addColumn(0, new Column("id"))
        table.setPrimaryKey(pk)
        def mappings = mappingPairs.collect { source, target ->
            new CompareControl.SchemaComparison(new CatalogAndSchema(null, source), new CatalogAndSchema(null, target))
        } as CompareControl.SchemaComparison[]
        def control = new DiffOutputControl(true, true, false, mappings)
        control.setQualifyNonDefaultIndexes(true, true)

        when:
        def changes = new MissingPrimaryKeyChangeGenerator().fixMissing(pk, control, oracle, oracle, null)

        then:
        changes.findAll { it instanceof CreateIndexChange }*.schemaName == ["B"]
        control.alreadyHandledMissing(IndexTarget.inSchema(backing, new Schema(null, handledSchema)), oracle)
        !control.alreadyHandledMissing(IndexTarget.inSchema(backing, new Schema(null, otherSchema)), oracle)

        where:
        mappingPairs             | handledSchema | otherSchema
        [["R", "A"], ["R", "B"]] | "B"           | "A"
        [["A", "B"]]            | "A"           | "B"
    }

    def "fixSchema maps the fallback drop schema when the comparison object is absent"() {
        given: "PrimaryKey with only a reference object in a non-default schema"
        def referencePk = new PrimaryKey()
        referencePk.setName("PK_REF")
        referencePk.setTable(new Table("ref_catalog", "ref_schema", "test_table"))
        referencePk.addColumn(0, new Column("id"))

        and: "Legacy differences without a comparison object"
        def differences = new ObjectDifferences(new CompareControl())
        differences.addDifference("someField", "oldValue", "newValue")

        and: "A non-identity schema mapping"
        def schemaComparisons = [
                new CompareControl.SchemaComparison(
                        new CatalogAndSchema("ref_catalog", "ref_schema"),
                        new CatalogAndSchema("comp_catalog", "comp_schema"))
        ] as CompareControl.SchemaComparison[]
        def generator = new ChangedPrimaryKeyChangeGenerator()
        def outputControl = new DiffOutputControl(true, true, false, schemaComparisons)
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when:
        def changes = generator.fixChanged(referencePk, differences, outputControl, referenceDatabase, comparisonDatabase, null)
        def mappedChanges = generator.fixSchema(changes, schemaComparisons)

        then:
        ((DropPrimaryKeyChange) mappedChanges[0]).catalogName == "comp_catalog"
        ((DropPrimaryKeyChange) mappedChanges[0]).schemaName == "comp_schema"
        ((AddPrimaryKeyChange) mappedChanges[1]).catalogName == "comp_catalog"
        ((AddPrimaryKeyChange) mappedChanges[1]).schemaName == "comp_schema"
    }
}
