package liquibase.diff.output.changelog.core

import liquibase.change.core.AddUniqueConstraintChange
import liquibase.change.core.DropUniqueConstraintChange
import liquibase.database.core.H2Database
import liquibase.diff.ObjectDifferences
import liquibase.diff.compare.CompareControl
import liquibase.diff.compare.DatabaseObjectComparatorFactory
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Column
import liquibase.structure.core.Index
import liquibase.structure.core.Table
import liquibase.structure.core.UniqueConstraint
import spock.lang.Specification

/**
 * Tests for ChangedUniqueConstraintChangeGenerator to verify it correctly uses comparison object
 * names for drop statements when unique constraint names differ between databases.
 *
 * This addresses issue #7461.
 */
class ChangedUniqueConstraintChangeGeneratorTest extends Specification {

    def "fixChanged uses comparison object name for drop statement when UC names differ"() {
        given: "Two UniqueConstraint objects with different constraint names"
        def referenceConstraintName = "UC_REFERENCE_NAME"
        def comparisonConstraintName = "UC_COMPARISON_NAME"

        // Reference UC (from reference database - desired state)
        def referenceUc = new UniqueConstraint()
        referenceUc.setName(referenceConstraintName)
        referenceUc.setRelation(new Table(null, "public", "test_table"))
        referenceUc.addColumn(0, new Column("unique_col"))

        // Comparison UC (from target database - current state)
        def comparisonUc = new UniqueConstraint()
        comparisonUc.setName(comparisonConstraintName)
        comparisonUc.setRelation(new Table(null, "public", "test_table"))
        comparisonUc.addColumn(0, new Column("unique_col"))

        and: "ObjectDifferences with both objects"
        def compareControl = new CompareControl()
        def differences = new ObjectDifferences(compareControl, referenceUc, comparisonUc)
        differences.addDifference("name", referenceConstraintName, comparisonConstraintName)

        and: "Generator and databases"
        def generator = new ChangedUniqueConstraintChangeGenerator()
        def outputControl = new DiffOutputControl()
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when: "Generating changes"
        def changes = generator.fixChanged(referenceUc, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then: "Should have 2 changes: drop and add"
        changes != null
        changes.length == 2

        and: "Drop statement uses COMPARISON database's constraint name (what exists in target DB)"
        changes[0] instanceof DropUniqueConstraintChange
        def dropChange = (DropUniqueConstraintChange) changes[0]
        dropChange.getConstraintName() == comparisonConstraintName

        and: "Add statement uses REFERENCE database's constraint name (desired state)"
        changes[1] instanceof AddUniqueConstraintChange
        def addChange = (AddUniqueConstraintChange) changes[1]
        addChange.getConstraintName() == referenceConstraintName
    }

    def "fixChanged fallbacks to reference object when comparison object is null for backward compatibility"() {
        given: "UniqueConstraint with only reference object (old behavior)"
        def constraintName = "UC_TEST"

        def referenceUc = new UniqueConstraint()
        referenceUc.setName(constraintName)
        referenceUc.setRelation(new Table(null, "public", "test_table"))
        referenceUc.addColumn(0, new Column("unique_col"))

        and: "ObjectDifferences with null comparison object (backward compatibility)"
        def compareControl = new CompareControl()
        def differences = new ObjectDifferences(compareControl)  // Old deprecated constructor
        differences.addDifference("someField", "oldValue", "newValue")

        and: "Generator and databases"
        def generator = new ChangedUniqueConstraintChangeGenerator()
        def outputControl = new DiffOutputControl()
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when: "Generating changes"
        def changes = generator.fixChanged(referenceUc, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then: "Should fallback to reference object for both drop and add"
        changes != null
        changes.length == 2

        and: "Drop uses reference object name when comparison is null"
        changes[0] instanceof DropUniqueConstraintChange
        def dropChange = (DropUniqueConstraintChange) changes[0]
        dropChange.getConstraintName() == constraintName

        and: "Add uses reference object name"
        changes[1] instanceof AddUniqueConstraintChange
        def addChange = (AddUniqueConstraintChange) changes[1]
        addChange.getConstraintName() == constraintName
    }

    def "fixChanged respects catalog and schema settings from comparison object"() {
        given: "Two UniqueConstraint objects with different names in different schemas"
        def referenceConstraintName = "UC_REF"
        def comparisonConstraintName = "UC_COMP"

        def referenceUc = new UniqueConstraint()
        referenceUc.setName(referenceConstraintName)
        referenceUc.setRelation(new Table("ref_catalog", "ref_schema", "test_table"))
        referenceUc.addColumn(0, new Column("unique_col"))

        def comparisonUc = new UniqueConstraint()
        comparisonUc.setName(comparisonConstraintName)
        comparisonUc.setRelation(new Table("comp_catalog", "comp_schema", "test_table"))
        comparisonUc.addColumn(0, new Column("unique_col"))

        and: "ObjectDifferences with both objects"
        def compareControl = new CompareControl()
        def differences = new ObjectDifferences(compareControl, referenceUc, comparisonUc)
        differences.addDifference("name", referenceConstraintName, comparisonConstraintName)

        and: "Generator with catalog and schema inclusion"
        def generator = new ChangedUniqueConstraintChangeGenerator()
        def outputControl = new DiffOutputControl(true, true, false, null)
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new H2Database()

        when: "Generating changes"
        def changes = generator.fixChanged(referenceUc, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then: "Drop uses comparison catalog and schema"
        changes != null
        changes.length == 2
        def dropChange = (DropUniqueConstraintChange) changes[0]
        dropChange.getCatalogName() == "comp_catalog"
        dropChange.getSchemaName() == "comp_schema"

        and: "Add uses reference catalog and schema"
        def addChange = (AddUniqueConstraintChange) changes[1]
        addChange.getCatalogName() == "ref_catalog"
        addChange.getSchemaName() == "ref_schema"
    }

    def "fixChanged delegates a UniqueConstraint backing Index and drops the target UC name (issues #7500/#7846)"() {
        given: "Reference UniqueConstraint 'UC_REF' backed by an Index named UC_IDX with column order [a, b]"
        def referenceTable = new Table(null, "public", "test_table")
        def refColA = new Column("a")
        def refColB = new Column("b")
        def referenceIndex = new Index()
        referenceIndex.setName("UC_IDX")
        referenceIndex.setRelation(referenceTable)
        referenceIndex.setColumns([refColA, refColB])
        referenceIndex.setUnique(true)
        def referenceUc = new UniqueConstraint()
        referenceUc.setName("UC_REF")
        referenceUc.setRelation(referenceTable)
        referenceUc.setColumns([refColA, refColB])
        referenceUc.setBackingIndex(referenceIndex)
        referenceTable.getUniqueConstraints().add(referenceUc)

        and: "Target UniqueConstraint 'UC_TARGET' backed by an Index also named UC_IDX with swapped column order [b, a]"
        def comparisonTable = new Table(null, "public", "test_table")
        def compColA = new Column("a")
        def compColB = new Column("b")
        def comparisonIndex = new Index()
        comparisonIndex.setName("UC_IDX")
        comparisonIndex.setRelation(comparisonTable)
        comparisonIndex.setColumns([compColB, compColA])
        comparisonIndex.setUnique(true)
        def comparisonUc = new UniqueConstraint()
        comparisonUc.setName("UC_TARGET")
        comparisonUc.setRelation(comparisonTable)
        comparisonUc.setColumns([compColB, compColA])
        comparisonUc.setBackingIndex(comparisonIndex)
        comparisonTable.getUniqueConstraints().add(comparisonUc)

        and: "ObjectDifferences describing the backing Index change (comparison object is the Index, not a UniqueConstraint)"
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

        when: "fixChanged on the backing Index delegates to the UniqueConstraint change generator"
        def changes = generator.fixChanged(referenceIndex, differences, outputControl, referenceDatabase, comparisonDatabase, null)

        then: "No ClassCastException (#7846); produces drop + add UniqueConstraint changes"
        noExceptionThrown()
        changes != null
        changes.length == 2
        changes[0] instanceof DropUniqueConstraintChange
        changes[1] instanceof AddUniqueConstraintChange

        and: "Drop uses the target UC name, add uses the reference UC name (#7500 preserved on the delegation path)"
        ((DropUniqueConstraintChange) changes[0]).getConstraintName() == "UC_TARGET"
        ((AddUniqueConstraintChange) changes[1]).getConstraintName() == "UC_REF"
    }

    def "fixChanged does not delegate a separately named user Index to the unchanged UniqueConstraint generator"() {
        given: "Reference UniqueConstraint backed by U_PERSON(c1) and a separate index IDX_PERSON(c1)"
        def referenceTable = new Table(null, "public", "test_table")
        def refCol1 = new Column("c1")
        def refCol2 = new Column("c2")
        def ucBackingIndex = new Index()
        ucBackingIndex.setName("U_PERSON")
        ucBackingIndex.setRelation(referenceTable)
        ucBackingIndex.setColumns([refCol1])
        ucBackingIndex.setUnique(true)
        def referenceUc = new UniqueConstraint()
        referenceUc.setName("UC_REF")
        referenceUc.setRelation(referenceTable)
        referenceUc.setColumns([refCol1])
        referenceUc.setBackingIndex(ucBackingIndex)
        referenceTable.getUniqueConstraints().add(referenceUc)
        def referenceUserIndex = new Index()
        referenceUserIndex.setName("IDX_PERSON")
        referenceUserIndex.setRelation(referenceTable)
        referenceUserIndex.setColumns([refCol1])

        and: "Comparison keeps the unique constraint (backed by U_PERSON(c1)) but the user index now covers c2"
        def comparisonTable = new Table(null, "public", "test_table")
        def compCol1 = new Column("c1")
        def compCol2 = new Column("c2")
        def comparisonUcBackingIndex = new Index()
        comparisonUcBackingIndex.setName("U_PERSON")
        comparisonUcBackingIndex.setRelation(comparisonTable)
        comparisonUcBackingIndex.setColumns([compCol1])
        comparisonUcBackingIndex.setUnique(true)
        def comparisonUc = new UniqueConstraint()
        comparisonUc.setName("UC_TARGET")
        comparisonUc.setRelation(comparisonTable)
        comparisonUc.setColumns([compCol1])
        comparisonUc.setBackingIndex(comparisonUcBackingIndex)
        comparisonTable.getUniqueConstraints().add(comparisonUc)
        def comparisonUserIndex = new Index()
        comparisonUserIndex.setName("IDX_PERSON")
        comparisonUserIndex.setRelation(comparisonTable)
        comparisonUserIndex.setColumns([compCol2])

        and: "ObjectDifferences describing only the user index change, as name-first pairing would narrow it"
        def differences = new ObjectDifferences(new CompareControl(), referenceUserIndex, comparisonUserIndex)
        differences.addDifference("columns", [refCol1], [compCol2])

        when: "fixChanged runs on the user index whose columns changed"
        def changes = new ChangedIndexChangeGenerator().fixChanged(referenceUserIndex, differences, new DiffOutputControl(), new H2Database(), new H2Database(), null)

        then: "Only the user index is dropped and recreated; the unchanged unique constraint is not replaced"
        noExceptionThrown()
        changes*.class*.simpleName == ["DropIndexChange", "CreateIndexChange"]
    }

    def "fixChanged does not delegate a named user Index to an unnamed UniqueConstraint backing example"() {
        given: "Reference UC with an unnamed backing example, stored U_PERSON(c1), and a user index on c1"
        def referenceTable = new Table(null, "public", "test_table")
        def refCol1 = new Column("c1")
        def refCol2 = new Column("c2")
        def storedUcIndex = new Index()
        storedUcIndex.setName("U_PERSON")
        storedUcIndex.setRelation(referenceTable)
        storedUcIndex.setColumns([refCol1])
        storedUcIndex.setUnique(true)
        referenceTable.getIndexes().add(storedUcIndex)
        def unnamedBacking = new Index()
        unnamedBacking.setRelation(referenceTable)
        unnamedBacking.setColumns([refCol1])
        def referenceUc = new UniqueConstraint()
        referenceUc.setName("UC_REF")
        referenceUc.setRelation(referenceTable)
        referenceUc.setColumns([refCol1])
        referenceUc.setBackingIndex(unnamedBacking)
        referenceTable.getUniqueConstraints().add(referenceUc)
        def referenceUserIndex = new Index()
        referenceUserIndex.setName("IDX_PERSON")
        referenceUserIndex.setRelation(referenceTable)
        referenceUserIndex.setColumns([refCol1])
        referenceTable.getIndexes().add(referenceUserIndex)

        and: "Comparison keeps U_PERSON(c1) but the user index now covers c2"
        def comparisonTable = new Table(null, "public", "test_table")
        def compCol1 = new Column("c1")
        def compCol2 = new Column("c2")
        def comparisonUcIndex = new Index()
        comparisonUcIndex.setName("U_PERSON")
        comparisonUcIndex.setRelation(comparisonTable)
        comparisonUcIndex.setColumns([compCol1])
        comparisonUcIndex.setUnique(true)
        comparisonTable.getIndexes().add(comparisonUcIndex)
        def comparisonUcBacking = new Index()
        comparisonUcBacking.setRelation(comparisonTable)
        comparisonUcBacking.setColumns([compCol1])
        def comparisonUc = new UniqueConstraint()
        comparisonUc.setName("UC_TARGET")
        comparisonUc.setRelation(comparisonTable)
        comparisonUc.setColumns([compCol1])
        comparisonUc.setBackingIndex(comparisonUcBacking)
        comparisonTable.getUniqueConstraints().add(comparisonUc)
        def comparisonUserIndex = new Index()
        comparisonUserIndex.setName("IDX_PERSON")
        comparisonUserIndex.setRelation(comparisonTable)
        comparisonUserIndex.setColumns([compCol2])
        comparisonTable.getIndexes().add(comparisonUserIndex)

        def differences = new ObjectDifferences(new CompareControl(), referenceUserIndex, comparisonUserIndex)
        differences.addDifference("columns", [refCol1], [compCol2])

        when: "fixChanged runs on the user index whose columns changed"
        def changes = new ChangedIndexChangeGenerator().fixChanged(referenceUserIndex, differences, new DiffOutputControl(), new H2Database(), new H2Database(), null)

        then: "Only the user index is dropped and recreated; the unchanged UC is not replaced"
        noExceptionThrown()
        changes*.class*.simpleName == ["DropIndexChange", "CreateIndexChange"]
    }

    def "fixChanged delegates the stored UniqueConstraint backing Index despite an unnamed backing example"() {
        given: "Reference UC with an unnamed backing example and a stored U_PERSON index"
        def referenceTable = new Table(null, "public", "test_table")
        def refCol1 = new Column("a")
        def refCol2 = new Column("b")
        def referenceIndex = new Index()
        referenceIndex.setName("U_PERSON")
        referenceIndex.setRelation(referenceTable)
        referenceIndex.setColumns([refCol1, refCol2])
        referenceIndex.setUnique(true)
        referenceTable.getIndexes().add(referenceIndex)
        def unnamedBacking = new Index()
        unnamedBacking.setRelation(referenceTable)
        unnamedBacking.setColumns([refCol1, refCol2])
        def referenceUc = new UniqueConstraint()
        referenceUc.setName("UC_REF")
        referenceUc.setRelation(referenceTable)
        referenceUc.setColumns([refCol1, refCol2])
        referenceUc.setBackingIndex(unnamedBacking)
        referenceTable.getUniqueConstraints().add(referenceUc)

        and: "Comparison U_PERSON index with columns swapped"
        def comparisonTable = new Table(null, "public", "test_table")
        def compCol1 = new Column("a")
        def compCol2 = new Column("b")
        def comparisonIndex = new Index()
        comparisonIndex.setName("U_PERSON")
        comparisonIndex.setRelation(comparisonTable)
        comparisonIndex.setColumns([compCol2, compCol1])
        comparisonIndex.setUnique(true)
        comparisonTable.getIndexes().add(comparisonIndex)
        def comparisonBacking = new Index()
        comparisonBacking.setRelation(comparisonTable)
        comparisonBacking.setColumns([compCol2, compCol1])
        def comparisonUc = new UniqueConstraint()
        comparisonUc.setName("UC_TARGET")
        comparisonUc.setRelation(comparisonTable)
        comparisonUc.setColumns([compCol2, compCol1])
        comparisonUc.setBackingIndex(comparisonBacking)
        comparisonTable.getUniqueConstraints().add(comparisonUc)

        def differences = new ObjectDifferences(new CompareControl(), referenceIndex, comparisonIndex)
        differences.addDifference("columns", [refCol1, refCol2], [compCol2, compCol1])

        when: "fixChanged runs on the actual U_PERSON backing index"
        def changes = new ChangedIndexChangeGenerator().fixChanged(referenceIndex, differences, new DiffOutputControl(), new H2Database(), new H2Database(), null)

        then: "Delegation to the UniqueConstraint generator is preserved"
        noExceptionThrown()
        changes*.class*.simpleName == ["DropUniqueConstraintChange", "AddUniqueConstraintChange"]
        ((DropUniqueConstraintChange) changes[0]).getConstraintName() == "UC_TARGET"
        ((AddUniqueConstraintChange) changes[1]).getConstraintName() == "UC_REF"
    }

}
