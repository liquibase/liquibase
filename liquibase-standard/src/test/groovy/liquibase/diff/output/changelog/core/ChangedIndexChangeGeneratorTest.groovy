package liquibase.diff.output.changelog.core

import liquibase.change.core.AddPrimaryKeyChange
import liquibase.change.core.CreateIndexChange
import liquibase.change.core.DropIndexChange
import liquibase.change.core.DropPrimaryKeyChange
import liquibase.database.core.H2Database
import liquibase.diff.ObjectDifferences
import liquibase.diff.compare.CompareControl
import liquibase.diff.compare.DatabaseObjectComparatorFactory
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Column
import liquibase.structure.core.Index
import liquibase.structure.core.PrimaryKey
import liquibase.structure.core.Table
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

    def "fixChanged does not delegate a separately named user Index to the unchanged PK generator"() {
        given: "Reference PK backed by PRIMARY(c1) and a separate index IDX_PERSON(c1)"
        def referenceTable = new Table(null, "public", "test_table")
        def refCol1 = new Column("c1")
        def refCol2 = new Column("c2")
        def pkBackingIndex = new Index()
        pkBackingIndex.setName("PRIMARY")
        pkBackingIndex.setRelation(referenceTable)
        pkBackingIndex.setColumns([refCol1])
        pkBackingIndex.setUnique(true)
        def referencePk = new PrimaryKey()
        referencePk.setName("PK_REF")
        referencePk.setTable(referenceTable)
        referencePk.addColumn(0, refCol1)
        referencePk.setBackingIndex(pkBackingIndex)
        referenceTable.setPrimaryKey(referencePk)
        def referenceUserIndex = new Index()
        referenceUserIndex.setName("IDX_PERSON")
        referenceUserIndex.setRelation(referenceTable)
        referenceUserIndex.setColumns([refCol1])

        and: "Comparison keeps the PK (backed by PRIMARY(c1)) but the user index now covers c2"
        def comparisonTable = new Table(null, "public", "test_table")
        def compCol1 = new Column("c1")
        def compCol2 = new Column("c2")
        def comparisonPkBackingIndex = new Index()
        comparisonPkBackingIndex.setName("PRIMARY")
        comparisonPkBackingIndex.setRelation(comparisonTable)
        comparisonPkBackingIndex.setColumns([compCol1])
        comparisonPkBackingIndex.setUnique(true)
        def comparisonPk = new PrimaryKey()
        comparisonPk.setName("PK_TARGET")
        comparisonPk.setTable(comparisonTable)
        comparisonPk.addColumn(0, compCol1)
        comparisonPk.setBackingIndex(comparisonPkBackingIndex)
        comparisonTable.setPrimaryKey(comparisonPk)
        def comparisonUserIndex = new Index()
        comparisonUserIndex.setName("IDX_PERSON")
        comparisonUserIndex.setRelation(comparisonTable)
        comparisonUserIndex.setColumns([compCol2])

        and: "ObjectDifferences describing only the user index change, as name-first pairing would narrow it"
        def differences = new ObjectDifferences(new CompareControl(), referenceUserIndex, comparisonUserIndex)
        differences.addDifference("columns", [refCol1], [compCol2])

        when: "fixChanged runs on the user index whose columns changed"
        def changes = new ChangedIndexChangeGenerator().fixChanged(referenceUserIndex, differences, new DiffOutputControl(), new H2Database(), new H2Database(), null)

        then: "Only the user index is dropped and recreated; the unchanged PK is not replaced"
        noExceptionThrown()
        changes.length == 2
        changes[0] instanceof DropIndexChange
        changes[1] instanceof CreateIndexChange
        ((DropIndexChange) changes[0]).getIndexName() == "IDX_PERSON"
        ((CreateIndexChange) changes[1]).getIndexName() == "IDX_PERSON"
    }

    def "fixChanged does not delegate a named user Index to an unnamed PK backing example"() {
        given: "Reference PK with an unnamed backing example, stored PRIMARY(c1), and a user index on c1"
        def referenceTable = new Table(null, "public", "test_table")
        def refCol1 = new Column("c1")
        def refCol2 = new Column("c2")
        def storedPkIndex = new Index()
        storedPkIndex.setName("PRIMARY")
        storedPkIndex.setRelation(referenceTable)
        storedPkIndex.setColumns([refCol1])
        storedPkIndex.setUnique(true)
        referenceTable.getIndexes().add(storedPkIndex)
        def unnamedBacking = new Index()
        unnamedBacking.setRelation(referenceTable)
        unnamedBacking.setColumns([refCol1])
        unnamedBacking.setUnique(true)
        def referencePk = new PrimaryKey()
        referencePk.setName("PK_REF")
        referencePk.setTable(referenceTable)
        referencePk.addColumn(0, refCol1)
        referencePk.setBackingIndex(unnamedBacking)
        referenceTable.setPrimaryKey(referencePk)
        def referenceUserIndex = new Index()
        referenceUserIndex.setName("IDX_PERSON")
        referenceUserIndex.setRelation(referenceTable)
        referenceUserIndex.setColumns([refCol1])
        referenceTable.getIndexes().add(referenceUserIndex)

        and: "Comparison keeps PRIMARY(c1) but the user index now covers c2"
        def comparisonTable = new Table(null, "public", "test_table")
        def compCol1 = new Column("c1")
        def compCol2 = new Column("c2")
        def comparisonPkIndex = new Index()
        comparisonPkIndex.setName("PRIMARY")
        comparisonPkIndex.setRelation(comparisonTable)
        comparisonPkIndex.setColumns([compCol1])
        comparisonPkIndex.setUnique(true)
        comparisonTable.getIndexes().add(comparisonPkIndex)
        def comparisonPk = new PrimaryKey()
        comparisonPk.setName("PK_TARGET")
        comparisonPk.setTable(comparisonTable)
        comparisonPk.addColumn(0, compCol1)
        comparisonPk.setBackingIndex(comparisonPkIndex)
        comparisonTable.setPrimaryKey(comparisonPk)
        def comparisonUserIndex = new Index()
        comparisonUserIndex.setName("IDX_PERSON")
        comparisonUserIndex.setRelation(comparisonTable)
        comparisonUserIndex.setColumns([compCol2])
        comparisonTable.getIndexes().add(comparisonUserIndex)

        and: "ObjectDifferences describing only the user index change"
        def differences = new ObjectDifferences(new CompareControl(), referenceUserIndex, comparisonUserIndex)
        differences.addDifference("columns", [refCol1], [compCol2])

        when: "fixChanged runs on the user index whose columns changed"
        def changes = new ChangedIndexChangeGenerator().fixChanged(referenceUserIndex, differences, new DiffOutputControl(), new H2Database(), new H2Database(), null)

        then: "Only the user index is dropped and recreated; the unchanged PK is not replaced"
        noExceptionThrown()
        changes.length == 2
        changes[0] instanceof DropIndexChange
        changes[1] instanceof CreateIndexChange
        ((DropIndexChange) changes[0]).getIndexName() == "IDX_PERSON"
        ((CreateIndexChange) changes[1]).getIndexName() == "IDX_PERSON"
    }

    def "fixChanged delegates the stored PK backing Index despite an unnamed backing example"() {
        given: "Reference PK with an unnamed backing example and a stored PRIMARY index"
        def referenceTable = new Table(null, "public", "test_table")
        def refCol1 = new Column("a")
        def refCol2 = new Column("b")
        def referenceIndex = new Index()
        referenceIndex.setName("PRIMARY")
        referenceIndex.setRelation(referenceTable)
        referenceIndex.setColumns([refCol1, refCol2])
        referenceIndex.setUnique(true)
        referenceTable.getIndexes().add(referenceIndex)
        def unnamedBacking = new Index()
        unnamedBacking.setRelation(referenceTable)
        unnamedBacking.setColumns([refCol1, refCol2])
        unnamedBacking.setUnique(true)
        def referencePk = new PrimaryKey()
        referencePk.setName("PK_REF")
        referencePk.setTable(referenceTable)
        referencePk.addColumn(0, refCol1)
        referencePk.addColumn(1, refCol2)
        referencePk.setBackingIndex(unnamedBacking)
        referenceTable.setPrimaryKey(referencePk)

        and: "Comparison PRIMARY index with columns swapped"
        def comparisonTable = new Table(null, "public", "test_table")
        def compCol1 = new Column("a")
        def compCol2 = new Column("b")
        def comparisonIndex = new Index()
        comparisonIndex.setName("PRIMARY")
        comparisonIndex.setRelation(comparisonTable)
        comparisonIndex.setColumns([compCol2, compCol1])
        comparisonIndex.setUnique(true)
        comparisonTable.getIndexes().add(comparisonIndex)
        def comparisonPk = new PrimaryKey()
        comparisonPk.setName("PK_TARGET")
        comparisonPk.setTable(comparisonTable)
        comparisonPk.addColumn(0, compCol2)
        comparisonPk.addColumn(1, compCol1)
        comparisonPk.setBackingIndex(comparisonIndex)
        comparisonTable.setPrimaryKey(comparisonPk)

        def differences = new ObjectDifferences(new CompareControl(), referenceIndex, comparisonIndex)
        differences.addDifference("columns", [refCol1, refCol2], [compCol2, compCol1])

        when: "fixChanged runs on the actual PRIMARY backing index"
        def changes = new ChangedIndexChangeGenerator().fixChanged(referenceIndex, differences, new DiffOutputControl(), new H2Database(), new H2Database(), null)

        then: "Delegation to the PK generator is preserved"
        noExceptionThrown()
        changes.length == 2
        changes[0] instanceof DropPrimaryKeyChange
        changes[1] instanceof AddPrimaryKeyChange
        ((DropPrimaryKeyChange) changes[0]).getConstraintName() == "PK_TARGET"
        ((AddPrimaryKeyChange) changes[1]).getConstraintName() == "PK_REF"
    }

}
