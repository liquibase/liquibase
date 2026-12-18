package liquibase.diff.output.changelog.core

import liquibase.CatalogAndSchema
import liquibase.change.core.AddPrimaryKeyChange
import liquibase.change.core.AddUniqueConstraintChange
import liquibase.change.core.CreateIndexChange
import liquibase.change.core.DropIndexChange
import liquibase.change.core.DropPrimaryKeyChange
import liquibase.change.core.DropUniqueConstraintChange
import liquibase.database.core.H2Database
import liquibase.diff.ObjectDifferences
import liquibase.diff.compare.CompareControl
import liquibase.diff.compare.DatabaseObjectComparatorFactory
import liquibase.diff.output.DiffOutputControl
import liquibase.diff.output.changelog.ChangeGeneratorFactory
import liquibase.structure.core.Column
import liquibase.structure.core.Index
import liquibase.structure.core.PrimaryKey
import liquibase.structure.core.Table
import liquibase.structure.core.UniqueConstraint
import spock.lang.Specification

/**
 * Tests for ChangedIndexChangeGenerator to verify it correctly uses comparison object
 * names for drop statements when index names differ between databases.
 *
 * This addresses issue #7461.
 */
class ChangedIndexChangeGeneratorTest extends Specification {

    def "fixChanged uses comparison object name for drop statement when index names differ"() {
        given: "Two Index objects with different names"
        def referenceIndexName = "IDX_REFERENCE_NAME"
        def comparisonIndexName = "IDX_COMPARISON_NAME"

        // Reference Index (from reference database - desired state)
        def referenceIndex = new Index()
        referenceIndex.setName(referenceIndexName)
        referenceIndex.setRelation(new Table(null, "public", "test_table"))
        referenceIndex.addColumn(new Column("column1"))
        referenceIndex.setUnique(false)

        // Comparison Index (from target database - current state)
        def comparisonIndex = new Index()
        comparisonIndex.setName(comparisonIndexName)
        comparisonIndex.setRelation(new Table(null, "public", "test_table"))
        comparisonIndex.addColumn(new Column("column1"))
        comparisonIndex.setUnique(false)

        and: "ObjectDifferences with both objects"
        def compareControl = new CompareControl()
        def differences = new ObjectDifferences(compareControl, referenceIndex, comparisonIndex)
        differences.addDifference("name", referenceIndexName, comparisonIndexName)

        and: "Generator and databases"
        def generator = new ChangedIndexChangeGenerator()
        def outputControl = new DiffOutputControl()
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when: "Generating changes"
        def changes = generator.fixChanged(referenceIndex, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then: "Should have 2 changes: drop and create"
        changes != null
        changes.length == 2

        and: "Drop statement uses COMPARISON database's index name (what exists in target DB)"
        changes[0] instanceof DropIndexChange
        def dropChange = (DropIndexChange) changes[0]
        dropChange.getIndexName() == comparisonIndexName

        and: "Create statement uses REFERENCE database's index name (desired state)"
        changes[1] instanceof CreateIndexChange
        def createChange = (CreateIndexChange) changes[1]
        createChange.getIndexName() == referenceIndexName
    }

    def "fixChanged fallbacks to reference object when comparison object is null for backward compatibility"() {
        given: "Index with only reference object (old behavior)"
        def indexName = "IDX_TEST"

        def referenceIndex = new Index()
        referenceIndex.setName(indexName)
        referenceIndex.setRelation(new Table(null, "public", "test_table"))
        referenceIndex.addColumn(new Column("column1"))
        referenceIndex.setUnique(false)

        and: "ObjectDifferences with null comparison object (backward compatibility)"
        def compareControl = new CompareControl()
        def differences = new ObjectDifferences(compareControl)  // Old deprecated constructor
        differences.addDifference("someField", "oldValue", "newValue")

        and: "Generator and databases"
        def generator = new ChangedIndexChangeGenerator()
        def outputControl = new DiffOutputControl()
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when: "Generating changes"
        def changes = generator.fixChanged(referenceIndex, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then: "Should fallback to reference object for both drop and create"
        changes != null
        changes.length == 2

        and: "Drop uses reference object name when comparison is null"
        changes[0] instanceof DropIndexChange
        def dropChange = (DropIndexChange) changes[0]
        dropChange.getIndexName() == indexName

        and: "Create uses reference object name"
        changes[1] instanceof CreateIndexChange
        def createChange = (CreateIndexChange) changes[1]
        createChange.getIndexName() == indexName
    }

    def "fixChanged maps the fallback drop schema when the comparison object is absent"() {
        given: "Index with only a reference object in a non-default schema"
        def referenceIndex = new Index("IDX_REF")
        referenceIndex.setRelation(new Table("ref_catalog", "ref_schema", "test_table"))
        referenceIndex.addColumn(new Column("column1"))
        referenceIndex.setUnique(false)

        and: "Legacy differences without a comparison object"
        def differences = new ObjectDifferences(new CompareControl())
        differences.addDifference("someField", "oldValue", "newValue")

        and: "Generator with a non-identity schema mapping"
        def schemaComparisons = [
                new CompareControl.SchemaComparison(
                        new CatalogAndSchema("ref_catalog", "ref_schema"),
                        new CatalogAndSchema("comp_catalog", "comp_schema"))
        ] as CompareControl.SchemaComparison[]
        def generator = new ChangedIndexChangeGenerator()
        def outputControl = new DiffOutputControl(true, true, false, schemaComparisons)
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when:
        def changes = generator.fixChanged(referenceIndex, differences, outputControl, referenceDatabase, comparisonDatabase, null)
        def mappedChanges = generator.fixSchema(changes, schemaComparisons)

        then: "Both drop and create target the mapped comparison schema and catalog"
        mappedChanges[0] instanceof DropIndexChange
        ((DropIndexChange) mappedChanges[0]).catalogName == "comp_catalog"
        ((DropIndexChange) mappedChanges[0]).schemaName == "comp_schema"
        mappedChanges[1] instanceof CreateIndexChange
        ((CreateIndexChange) mappedChanges[1]).catalogName == "comp_catalog"
        ((CreateIndexChange) mappedChanges[1]).schemaName == "comp_schema"
    }

    def "fixChanged respects catalog and schema settings from comparison object"() {
        given: "Two Index objects with different names in different schemas"
        def referenceIndexName = "IDX_REF"
        def comparisonIndexName = "IDX_COMP"

        def referenceIndex = new Index()
        referenceIndex.setName(referenceIndexName)
        referenceIndex.setRelation(new Table("ref_catalog", "ref_schema", "test_table"))
        referenceIndex.addColumn(new Column("column1"))
        referenceIndex.setUnique(false)

        def comparisonIndex = new Index()
        comparisonIndex.setName(comparisonIndexName)
        comparisonIndex.setRelation(new Table("comp_catalog", "comp_schema", "test_table"))
        comparisonIndex.addColumn(new Column("column1"))
        comparisonIndex.setUnique(false)

        and: "ObjectDifferences with both objects"
        def compareControl = new CompareControl()
        def differences = new ObjectDifferences(compareControl, referenceIndex, comparisonIndex)
        differences.addDifference("name", referenceIndexName, comparisonIndexName)

        and: "Generator with catalog and schema inclusion"
        def generator = new ChangedIndexChangeGenerator()
        def outputControl = new DiffOutputControl(true, true, false, null)
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when: "Generating changes"
        def changes = generator.fixChanged(referenceIndex, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then: "Drop uses comparison catalog and schema"
        changes != null
        changes.length == 2
        def dropChange = (DropIndexChange) changes[0]
        dropChange.getCatalogName() == "comp_catalog"
        dropChange.getSchemaName() == "comp_schema"

        and: "Create uses reference catalog and schema"
        def createChange = (CreateIndexChange) changes[1]
        createChange.getCatalogName() == "ref_catalog"
        createChange.getSchemaName() == "ref_schema"
    }

    def "fixChanged corrects an ordinary index that shares columns with a unique-constraint backing index"() {
        given: "Reference table with an unchanged unique constraint backing index and an ordinary index on the same columns"
        def referenceTable = new Table(null, "public", "test_table")
        def refColA = new Column("a")
        def refBackingIndex = new Index("idx_uc")
        refBackingIndex.setRelation(referenceTable)
        refBackingIndex.setColumns([refColA])
        refBackingIndex.setUnique(true)
        def referenceUc = new UniqueConstraint()
        referenceUc.setName("uc_test")
        referenceUc.setRelation(referenceTable)
        referenceUc.setColumns([refColA])
        referenceUc.setBackingIndex(refBackingIndex)
        referenceTable.getUniqueConstraints().add(referenceUc)
        def referenceIndex = new Index("idx_plain")
        referenceIndex.setRelation(referenceTable)
        referenceIndex.setColumns([refColA])
        referenceIndex.setUnique(false)

        and: "Target table with the same unchanged unique constraint but a different column on the ordinary index"
        def comparisonTable = new Table(null, "public", "test_table")
        def compColA = new Column("a")
        def compColB = new Column("b")
        def compBackingIndex = new Index("idx_uc")
        compBackingIndex.setRelation(comparisonTable)
        compBackingIndex.setColumns([compColA])
        compBackingIndex.setUnique(true)
        def comparisonUc = new UniqueConstraint()
        comparisonUc.setName("uc_test")
        comparisonUc.setRelation(comparisonTable)
        comparisonUc.setColumns([compColA])
        comparisonUc.setBackingIndex(compBackingIndex)
        comparisonTable.getUniqueConstraints().add(comparisonUc)
        def comparisonIndex = new Index("idx_plain")
        comparisonIndex.setRelation(comparisonTable)
        comparisonIndex.setColumns([compColB])
        comparisonIndex.setUnique(false)

        and: "Differences for the ordinary index"
        def differences = new ObjectDifferences(new CompareControl(), referenceIndex, comparisonIndex)
        differences.addDifference("columns", [refColA], [compColB])

        and: "Generator and databases"
        def generator = new ChangedIndexChangeGenerator()
        def outputControl = new DiffOutputControl()
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when:
        def changes = generator.fixChanged(referenceIndex, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then: "The ordinary index is dropped and recreated instead of delegating to the unique constraint"
        changes != null
        changes.length == 2
        changes[0] instanceof DropIndexChange
        ((DropIndexChange) changes[0]).indexName == "idx_plain"
        changes[1] instanceof CreateIndexChange
        ((CreateIndexChange) changes[1]).indexName == "idx_plain"
        changes.findAll { it instanceof DropUniqueConstraintChange || it instanceof AddUniqueConstraintChange }.isEmpty()
    }

    def "fixChanged drops the comparison unique constraint backed by the matched index"() {
        given: "Reference unique constraint backed by index idx_target on columns [a, b]"
        def referenceTable = new Table(null, "public", "test_table")
        def refColA = new Column("a")
        def refColB = new Column("b")
        def referenceIndex = new Index("idx_target")
        referenceIndex.setRelation(referenceTable)
        referenceIndex.setColumns([refColA, refColB])
        referenceIndex.setUnique(true)
        def referenceUc = new UniqueConstraint()
        referenceUc.setName("uc_ref")
        referenceUc.setRelation(referenceTable)
        referenceUc.setColumns([refColA, refColB])
        referenceUc.setBackingIndex(referenceIndex)
        referenceTable.getUniqueConstraints().add(referenceUc)

        and: "Comparison table with an unrelated same-column unique constraint listed first, then the paired one"
        def comparisonTable = new Table(null, "public", "test_table")
        def compColA = new Column("a")
        def compColB = new Column("b")
        def comparisonOtherIndex = new Index("idx_other")
        comparisonOtherIndex.setRelation(comparisonTable)
        comparisonOtherIndex.setColumns([compColB, compColA])
        comparisonOtherIndex.setUnique(true)
        def comparisonOtherUc = new UniqueConstraint()
        comparisonOtherUc.setName("uc_other")
        comparisonOtherUc.setRelation(comparisonTable)
        comparisonOtherUc.setColumns([compColB, compColA])
        comparisonOtherUc.setBackingIndex(comparisonOtherIndex)
        comparisonTable.getUniqueConstraints().add(comparisonOtherUc)

        def comparisonIndex = new Index("idx_target")
        comparisonIndex.setRelation(comparisonTable)
        comparisonIndex.setColumns([compColB, compColA])
        comparisonIndex.setUnique(true)
        def comparisonUc = new UniqueConstraint()
        comparisonUc.setName("uc_target")
        comparisonUc.setRelation(comparisonTable)
        comparisonUc.setColumns([compColB, compColA])
        comparisonUc.setBackingIndex(comparisonIndex)
        comparisonTable.getUniqueConstraints().add(comparisonUc)

        and: "Differences for the changed backing index"
        def differences = new ObjectDifferences(new CompareControl(), referenceIndex, comparisonIndex)
        differences.addDifference("columns", [refColA, refColB], [compColB, compColA])

        and: "Generator and databases"
        def generator = new ChangedIndexChangeGenerator()
        def outputControl = new DiffOutputControl()
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when:
        def changes = generator.fixChanged(referenceIndex, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then:
        changes.length == 2
        changes[0] instanceof DropUniqueConstraintChange
        ((DropUniqueConstraintChange) changes[0]).constraintName == "uc_target"
        changes[1] instanceof AddUniqueConstraintChange
        ((AddUniqueConstraintChange) changes[1]).constraintName == "uc_ref"
    }

    def "fixChanged delegates a PK backing Index and drops the target PK name (issues #7500/#7846)"() {
        given: "Reference PK 'PK_REF' backed by an Index named PRIMARY with column order [a, b]"
        def referenceTable = new Table(null, "public", "test_table")
        def refColA = new Column("a")
        def refColB = new Column("b")
        def referenceIndex = new Index()
        referenceIndex.setName("PRIMARY")
        referenceIndex.setRelation(referenceTable)
        referenceIndex.setColumns([refColA, refColB])
        referenceIndex.setUnique(true)
        def referencePk = new PrimaryKey()
        referencePk.setName("PK_REF")
        referencePk.setTable(referenceTable)
        referencePk.addColumn(0, refColA)
        referencePk.addColumn(1, refColB)
        referencePk.setBackingIndex(referenceIndex)
        referenceTable.setPrimaryKey(referencePk)

        and: "Target PK 'PK_TARGET' backed by an Index also named PRIMARY with swapped column order [b, a]"
        def comparisonTable = new Table(null, "public", "test_table")
        def compColA = new Column("a")
        def compColB = new Column("b")
        def comparisonIndex = new Index()
        comparisonIndex.setName("PRIMARY")
        comparisonIndex.setRelation(comparisonTable)
        comparisonIndex.setColumns([compColB, compColA])
        comparisonIndex.setUnique(true)
        def comparisonPk = new PrimaryKey()
        comparisonPk.setName("PK_TARGET")
        comparisonPk.setTable(comparisonTable)
        comparisonPk.addColumn(0, compColB)
        comparisonPk.addColumn(1, compColA)
        comparisonPk.setBackingIndex(comparisonIndex)
        comparisonTable.setPrimaryKey(comparisonPk)

        and: "ObjectDifferences describing the backing Index change (comparison object is the Index, not a PrimaryKey)"
        def compareControl = new CompareControl()
        def differences = new ObjectDifferences(compareControl, referenceIndex, comparisonIndex)
        differences.addDifference("columns", [refColA, refColB], [compColB, compColA])

        and: "Generator and databases"
        def generator = new ChangedIndexChangeGenerator()
        def outputControl = new DiffOutputControl()
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        and: "Both backing indexes are the same logical object (same name, swapped columns), as the diff pipeline would pair them"
        DatabaseObjectComparatorFactory.getInstance().isSameObject(referenceIndex, comparisonIndex, differences.getSchemaComparisons(), comparisonDatabase)

        when: "fixChanged on the backing Index delegates to the PrimaryKey change generator"
        def changes = generator.fixChanged(referenceIndex, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then: "No ClassCastException (#7846); produces drop + add PrimaryKey changes"
        noExceptionThrown()
        changes != null
        changes.length == 2
        changes[0] instanceof DropPrimaryKeyChange
        changes[1] instanceof AddPrimaryKeyChange

        and: "Drop uses the target PK name, add uses the reference PK name (#7500 preserved on the delegation path)"
        ((DropPrimaryKeyChange) changes[0]).getConstraintName() == "PK_TARGET"
        ((AddPrimaryKeyChange) changes[1]).getConstraintName() == "PK_REF"
    }

    def "delegated primary key changes target the mapped comparison schema for drop and add"() {
        given: "Reference PK backed by an index in schema a"
        def referenceTable = new Table("cat", "a", "test_table")
        def refColA = new Column("a")
        def refColB = new Column("b")
        def referenceIndex = new Index("PRIMARY")
        referenceIndex.setRelation(referenceTable)
        referenceIndex.setColumns([refColA, refColB])
        referenceIndex.setUnique(true)
        def referencePk = new PrimaryKey()
        referencePk.setName("PK_REF")
        referencePk.setTable(referenceTable)
        referencePk.addColumn(0, refColA)
        referencePk.addColumn(1, refColB)
        referencePk.setBackingIndex(referenceIndex)
        referenceTable.setPrimaryKey(referencePk)

        and: "Target PK backed by the matching index in schema b"
        def comparisonTable = new Table("cat", "b", "test_table")
        def compColA = new Column("a")
        def compColB = new Column("b")
        def comparisonIndex = new Index("PRIMARY")
        comparisonIndex.setRelation(comparisonTable)
        comparisonIndex.setColumns([compColB, compColA])
        comparisonIndex.setUnique(true)
        def comparisonPk = new PrimaryKey()
        comparisonPk.setName("PK_TARGET")
        comparisonPk.setTable(comparisonTable)
        comparisonPk.addColumn(0, compColB)
        comparisonPk.addColumn(1, compColA)
        comparisonPk.setBackingIndex(comparisonIndex)
        comparisonTable.setPrimaryKey(comparisonPk)

        and: "Schema mapping a to b and differences for the backing index"
        def schemaComparisons = [
                new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "a"),
                        new CatalogAndSchema("cat", "b"))
        ] as CompareControl.SchemaComparison[]
        def compareControl = new CompareControl(schemaComparisons, [Index] as Set)
        def differences = new ObjectDifferences(compareControl, referenceIndex, comparisonIndex)
        differences.addDifference("columns", [refColA, refColB], [compColB, compColA])

        and: "Generator chain and output control with schema-qualified output"
        def outputControl = new DiffOutputControl(false, true, false, schemaComparisons)
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when: "the change generator chain handles the changed backing index"
        def changes = ChangeGeneratorFactory.instance.fixChanged(
                referenceIndex, differences, outputControl, referenceDatabase, comparisonDatabase)

        then: "both changes target the comparison schema and keep their constraint names"
        changes != null
        changes.length == 2
        changes[0] instanceof DropPrimaryKeyChange
        ((DropPrimaryKeyChange) changes[0]).constraintName == "PK_TARGET"
        ((DropPrimaryKeyChange) changes[0]).schemaName == "b"
        changes[1] instanceof AddPrimaryKeyChange
        ((AddPrimaryKeyChange) changes[1]).constraintName == "PK_REF"
        ((AddPrimaryKeyChange) changes[1]).schemaName == "b"
    }

    def "delegated unique constraint changes target the mapped comparison schema for drop and add"() {
        given: "Reference unique constraint backed by an index in schema a"
        def referenceTable = new Table("cat", "a", "test_table")
        def refColA = new Column("a")
        def refColB = new Column("b")
        def referenceIndex = new Index("UC_IDX")
        referenceIndex.setRelation(referenceTable)
        referenceIndex.setColumns([refColA, refColB])
        referenceIndex.setUnique(true)
        def referenceUc = new UniqueConstraint()
        referenceUc.setName("UC_REF")
        referenceUc.setRelation(referenceTable)
        referenceUc.setColumns([refColA, refColB])
        referenceUc.setBackingIndex(referenceIndex)
        referenceTable.getUniqueConstraints().add(referenceUc)

        and: "Target unique constraint backed by the matching index in schema b"
        def comparisonTable = new Table("cat", "b", "test_table")
        def compColA = new Column("a")
        def compColB = new Column("b")
        def comparisonIndex = new Index("UC_IDX")
        comparisonIndex.setRelation(comparisonTable)
        comparisonIndex.setColumns([compColB, compColA])
        comparisonIndex.setUnique(true)
        def comparisonUc = new UniqueConstraint()
        comparisonUc.setName("UC_TARGET")
        comparisonUc.setRelation(comparisonTable)
        comparisonUc.setColumns([compColB, compColA])
        comparisonUc.setBackingIndex(comparisonIndex)
        comparisonTable.getUniqueConstraints().add(comparisonUc)

        and: "Schema mapping a to b and differences for the backing index"
        def schemaComparisons = [
                new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "a"),
                        new CatalogAndSchema("cat", "b"))
        ] as CompareControl.SchemaComparison[]
        def compareControl = new CompareControl(schemaComparisons, [Index] as Set)
        def differences = new ObjectDifferences(compareControl, referenceIndex, comparisonIndex)
        differences.addDifference("columns", [refColA, refColB], [compColB, compColA])

        and: "Generator chain and output control with schema-qualified output"
        def outputControl = new DiffOutputControl(false, true, false, schemaComparisons)
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when: "the change generator chain handles the changed backing index"
        def changes = ChangeGeneratorFactory.instance.fixChanged(
                referenceIndex, differences, outputControl, referenceDatabase, comparisonDatabase)

        then: "both changes target the comparison schema and keep their constraint names"
        changes != null
        changes.length == 2
        changes[0] instanceof DropUniqueConstraintChange
        ((DropUniqueConstraintChange) changes[0]).constraintName == "UC_TARGET"
        ((DropUniqueConstraintChange) changes[0]).schemaName == "b"
        changes[1] instanceof AddUniqueConstraintChange
        ((AddUniqueConstraintChange) changes[1]).constraintName == "UC_REF"
        ((AddUniqueConstraintChange) changes[1]).schemaName == "b"
    }
}
