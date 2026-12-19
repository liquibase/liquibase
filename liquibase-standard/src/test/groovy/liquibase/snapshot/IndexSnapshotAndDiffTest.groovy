package liquibase.snapshot

import liquibase.CatalogAndSchema
import liquibase.change.Change
import liquibase.change.core.AddUniqueConstraintChange
import liquibase.change.core.CreateIndexChange
import liquibase.change.core.CreateTableChange
import liquibase.change.core.DropIndexChange
import liquibase.change.core.DropUniqueConstraintChange
import liquibase.change.core.InsertDataChange
import liquibase.changelog.ChangeLogParameters
import liquibase.command.CommandScope
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.database.core.H2Database
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.jvm.JdbcConnection
import liquibase.diff.DiffResult
import liquibase.diff.IndexTarget
import liquibase.diff.compare.CompareControl
import liquibase.diff.compare.DatabaseObjectComparatorFactory
import liquibase.diff.compare.core.DefaultDatabaseObjectComparator
import liquibase.diff.core.StandardDiffGenerator
import liquibase.diff.output.DiffOutputControl
import liquibase.diff.output.changelog.DiffToChangeLog
import liquibase.diff.output.changelog.core.MissingUniqueConstraintChangeGenerator
import liquibase.exception.DatabaseException
import liquibase.parser.ChangeLogParserFactory
import liquibase.resource.DirectoryResourceAccessor
import liquibase.structure.DatabaseObject
import liquibase.structure.core.Column
import liquibase.structure.core.Index
import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import liquibase.structure.core.UniqueConstraint
import spock.lang.Specification
import spock.lang.TempDir

import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID

/**
 * Behavioral coverage for snapshotting and diffing indexes that share columns.
 */
class IndexSnapshotAndDiffTest extends Specification {

    private final List<Connection> connections = []

    def cleanup() {
        connections.each { connection ->
            try {
                connection.close()
            } catch (Exception ignored) {
            }
        }
        connections.clear()
    }

    def "snapshot keeps separately named indexes that cover the same column"() {
        given:
        def database = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))",
                "CREATE INDEX idxName1 ON person(firstname)",
                "CREATE INDEX idxName2 ON person(firstname)")

        when:
        def snapshot = snapshotH2(database)

        then:
        indexNames(snapshot) == ["IDXNAME1", "IDXNAME2"] as Set
    }

    def "snapshot keeps separately named composite indexes that cover the same columns"() {
        given:
        def database = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))",
                "CREATE INDEX idxComposite2 ON person(firstname, lastname)",
                "CREATE INDEX idxComposite1 ON person(firstname, lastname)")

        when:
        def snapshot = snapshotH2(database)

        then:
        indexNames(snapshot) == ["IDXCOMPOSITE1", "IDXCOMPOSITE2"] as Set
        snapshot.get(Index).every { index ->
            index.columns*.name.collect { it.toUpperCase() } == ["FIRSTNAME", "LASTNAME"]
        }
    }

    def "snapshot keeps a unique and a non-unique index that cover the same column"() {
        given:
        def database = h2(
                "CREATE TABLE person (firstname VARCHAR(50))",
                "CREATE UNIQUE INDEX idxUnique ON person(firstname)",
                "CREATE INDEX idxPlain ON person(firstname)")

        when:
        def snapshot = snapshotH2(database)

        then:
        indexNames(snapshot) == ["IDXUNIQUE", "IDXPLAIN"] as Set
        snapshot.get(Index).find { it.name.equalsIgnoreCase("idxUnique") }.isUnique()
        !snapshot.get(Index).find { it.name.equalsIgnoreCase("idxPlain") }.isUnique()
    }

    def "snapshot deduplicates an index and preserves an unnamed backing index reference"() {
        given:
        def database = h2(
                "CREATE TABLE person (firstname VARCHAR(50), CONSTRAINT uq_person_firstname UNIQUE (firstname))")

        when:
        def snapshot = snapshotH2(database, UniqueConstraint)

        then:
        def indexes = snapshot.get(Index)
        indexes.size() == 1
        def constraint = snapshot.get(UniqueConstraint).iterator().next()
        def backingIndex = constraint.getBackingIndex()
        backingIndex != null
        indexes.iterator().next().is(backingIndex)
    }

    def "snapshot keeps named indexes discovered in reverse order"() {
        given:
        def database = new MySQLDatabase()
        def table = new Table("cat", "sch", "person")
        def first = index("idxName1", table, "firstname")
        def second = index("idxName2", table, "firstname")
        def snapshot = new StandaloneIndexSnapshot(database, [second, first])

        when:
        snapshot.includeIndex(first)
        snapshot.includeIndex(second)

        then:
        indexNames(snapshot) == ["idxName1", "idxName2"] as Set
    }

    def "snapshot keeps a named index alongside a same-column unique constraint backing index"() {
        given:
        def database = h2(
                "CREATE TABLE person (firstname VARCHAR(50))",
                "ALTER TABLE person ADD CONSTRAINT uq_person_firstname UNIQUE (firstname)",
                "CREATE INDEX idxName1 ON person(firstname)")

        when:
        def snapshot = snapshotH2(database, UniqueConstraint)

        then:
        def indexes = snapshot.get(Index)
        indexes.size() == 2
        def constraint = snapshot.get(UniqueConstraint).iterator().next()
        def backingIndex = constraint.getBackingIndex()
        backingIndex != null
        indexes.any { it.is(backingIndex) }
        indexes.collect { it.name.toUpperCase() } as Set == ["IDXNAME1", backingIndex.name.toUpperCase()] as Set
    }

    def "snapshot keep both case-sensitive index names as separate indexes"() {
        given:
        def database = new MySQLDatabase()
        database.setCaseSensitive(true)
        def table = new Table("cat", "sch", "person")
        def first = index("idx", table, "firstname")
        def second = index("IDX", table, "firstname")
        def snapshot = new StandaloneIndexSnapshot(database, [first, second])

        when:
        snapshot.includeIndex(first)
        snapshot.includeIndex(second)

        then:
        snapshot.get(Index).size() == 2
        indexNames(snapshot) == ["idx", "IDX"] as Set
    }

    def "snapshot treats differently cased index names as one index when identifiers are case-insensitive"() {
        given:
        def database = new MySQLDatabase()
        database.setCaseSensitive(false)
        def table = new Table("cat", "sch", "person")
        def first = index("idx", table, "firstname")
        def second = index("IDX", table, "firstname")
        def snapshot = new StandaloneIndexSnapshot(database, [first, second])

        when:
        def includedFirst = snapshot.includeIndex(first)
        def includedSecond = snapshot.includeIndex(second)

        then:
        includedSecond.is(includedFirst)
        snapshot.get(Index).size() == 1
    }

    def "failed lookup of a differently named index does not hide a same-column index"() {
        given:
        def database = new MySQLDatabase()
        def table = new Table("cat", "sch", "person")
        def first = index("idxName1", table, "firstname")
        def missing = index("idxMissing", table, "firstname")
        def snapshot = new StandaloneIndexSnapshot(database, [first])

        when:
        def absent = snapshot.includeIndex(missing)
        def found = snapshot.includeIndex(first)

        then:
        absent == null
        found.is(first)
        indexNames(snapshot) == ["idxName1"] as Set
    }

    def "unnamed index examples keep matching a named index by columns"() {
        given:
        def database = new MySQLDatabase()
        def table = new Table("cat", "sch", "person")
        def named = index("idxName1", table, "firstname")
        def unnamed = new Index().setRelation(table).addColumn(new Column("firstname"))
        def snapshot = new StandaloneIndexSnapshot(database, [named])

        when:
        def includedNamed = snapshot.includeIndex(named)
        def includedUnnamed = snapshot.includeIndex(unnamed)

        then:
        includedUnnamed.is(includedNamed)
        snapshot.get(Index).size() == 1
    }

    def "diff reports a missing index when the reference has two indexes and the comparison has one"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def referenceSnapshot = snapshotWith(reference, [
                index("idxName1", table(), "firstname"),
                index("idxName2", table(), "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxName1", table(), "firstname")])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }*.name == ["idxName2"]
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "diff reports an unexpected index when the reference has one index and the comparison has two"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def referenceSnapshot = snapshotWith(reference, [
                index("idxName1", table(), "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxName1", table(), "firstname"),
                index("idxName2", table(), "firstname")])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }*.name == ["idxName2"]
        result.changedObjects.isEmpty()
    }

    def "diff considers identical sets of indexes equal when discovery order differs"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def referenceSnapshot = snapshotWith(reference, [
                index("idxName1", table(), "firstname"),
                index("idxName2", table(), "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxName2", table(), "firstname"),
                index("idxName1", table(), "firstname")])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        referenceSnapshot.get(Index).size() == 2
        comparisonSnapshot.get(Index).size() == 2
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "diff matches differently named indexes with equivalent columns"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def referenceSnapshot = snapshotWith(reference, [
                index("idxReference", table(), "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxComparison", table(), "firstname")])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "diff prioritizes exact index names over column based matching"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def referenceSnapshot = snapshotWith(reference, [
                index("idxName1", table(), "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxName2", table(), "firstname"),
                index("idxName1", table(), "firstname")])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }*.name == ["idxName2"]
    }

    def "diff reports both differences when exact names pair indexes with different uniqueness"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def referenceSnapshot = snapshotWith(reference, [
                index("idxUnique", table(), "firstname").setUnique(true),
                index("idxPlain", table(), "firstname").setUnique(false)])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxUnique", table(), "firstname").setUnique(false),
                index("idxPlain", table(), "firstname").setUnique(true)])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.keySet().findAll { it instanceof Index }*.name as Set == ["idxUnique", "idxPlain"] as Set
    }

    def "diff keeps composite indexes with the same names and columns equal"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def referenceSnapshot = snapshotWith(reference, [
                index("idxComposite", table(), "firstname", "lastname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxComposite", table(), "firstname", "lastname")])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "diff treats differently cased index names as one index when identifiers are case-insensitive"() {
        given:
        def reference = new MySQLDatabase()
        reference.setCaseSensitive(false)
        def comparison = new MySQLDatabase()
        comparison.setCaseSensitive(false)
        def referenceSnapshot = snapshotWith(reference, [
                index("idxName1", table(), "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("IDXNAME1", table(), "firstname")])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "diff treats differently cased index names as separate indexes when identifiers are case-sensitive"() {
        given:
        def reference = new MySQLDatabase()
        reference.setCaseSensitive(true)
        def comparison = new MySQLDatabase()
        comparison.setCaseSensitive(true)
        def referenceSnapshot = snapshotWith(reference, [
                index("idx", table(), "firstname"),
                index("IDX", table(), "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idx", table(), "firstname")])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }*.name == ["IDX"]
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "diff reports an unexpected differently cased index when identifiers are case-sensitive"() {
        given:
        def reference = new MySQLDatabase()
        reference.setCaseSensitive(true)
        def comparison = new MySQLDatabase()
        comparison.setCaseSensitive(true)
        def referenceSnapshot = snapshotWith(reference, [
                index("idx", table(), "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idx", table(), "firstname"),
                index("IDX", table(), "firstname")])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }*.name == ["IDX"]
        result.changedObjects.isEmpty()
    }

    def "diff pairs clustered and non-clustered copies of one index instead of treating them as duplicates"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def referenceSnapshot = snapshotWith(reference, [
                index("idxName1", table(), "firstname").setClustered(true)])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxName1", table(), "firstname").setClustered(false)])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.keySet().findAll { it instanceof Index }*.name == ["idxName1"]
    }

    def "end-to-end snapshot and diff detect a missing index in a second database"() {
        given:
        def reference = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))",
                "CREATE INDEX idxName1 ON person(firstname)",
                "CREATE INDEX idxName2 ON person(firstname)")
        def comparison = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))",
                "CREATE INDEX idxName1 ON person(firstname)")
        def referenceSnapshot = snapshotH2(reference)
        def comparisonSnapshot = snapshotH2(comparison)

        when:
        def result = diffWithSnapshots(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }*.name.collect { it.toUpperCase() } == ["IDXNAME2"]
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "end-to-end snapshot and diff detect an unexpected index in a second database"() {
        given:
        def reference = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))",
                "CREATE INDEX idxName1 ON person(firstname)")
        def comparison = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))",
                "CREATE INDEX idxName1 ON person(firstname)",
                "CREATE INDEX idxName2 ON person(firstname)")
        def referenceSnapshot = snapshotH2(reference)
        def comparisonSnapshot = snapshotH2(comparison)

        when:
        def result = diffWithSnapshots(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }*.name.collect { it.toUpperCase() } == ["IDXNAME2"]
        result.changedObjects.isEmpty()
    }

    def "changelog creates a missing separately named same-column index"() {
        given:
        def reference = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))",
                "CREATE INDEX idxName1 ON person(firstname)",
                "CREATE INDEX idxName2 ON person(firstname)")
        def comparison = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))",
                "CREATE INDEX idxName1 ON person(firstname)")
        def referenceSnapshot = snapshotH2(reference)
        def comparisonSnapshot = snapshotH2(comparison)

        when:
        def changes = generateChanges(referenceSnapshot, comparisonSnapshot)

        then:
        changes.findAll { it instanceof CreateIndexChange }*.indexName*.toUpperCase() == ["IDXNAME2"]
        changes.findAll { it instanceof DropIndexChange }.isEmpty()
    }

    def "changelog drops an unexpected separately named same-column index"() {
        given:
        def reference = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))",
                "CREATE INDEX idxName1 ON person(firstname)")
        def comparison = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))",
                "CREATE INDEX idxName1 ON person(firstname)",
                "CREATE INDEX idxName2 ON person(firstname)")
        def referenceSnapshot = snapshotH2(reference)
        def comparisonSnapshot = snapshotH2(comparison)

        when:
        def changes = generateChanges(referenceSnapshot, comparisonSnapshot)

        then:
        changes.findAll { it instanceof DropIndexChange }*.indexName*.toUpperCase() == ["IDXNAME2"]
        changes.findAll { it instanceof CreateIndexChange }.isEmpty()
    }

    def "changelog applies changes for every independently named same-column index"() {
        given:
        def reference = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))",
                "CREATE INDEX idxName1 ON person(firstname)",
                "CREATE INDEX idxName2 ON person(firstname)")
        def comparison = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))",
                "CREATE INDEX idxName1 ON person(lastname)",
                "CREATE INDEX idxName2 ON person(lastname)")
        def referenceSnapshot = snapshotH2(reference)
        def comparisonSnapshot = snapshotH2(comparison)

        when:
        def changes = generateChanges(referenceSnapshot, comparisonSnapshot)

        then:
        changes.findAll { it instanceof CreateIndexChange }*.indexName*.toUpperCase() as Set ==
                ["IDXNAME1", "IDXNAME2"] as Set
        changes.findAll { it instanceof DropIndexChange }*.indexName*.toUpperCase() as Set ==
                ["IDXNAME1", "IDXNAME2"] as Set
    }

    def "changelog creates a separately named same-column index when a missing unique constraint is added"() {
        given:
        def reference = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50), CONSTRAINT uq_person_firstname UNIQUE (firstname))",
                "CREATE INDEX idxName2 ON person(firstname)")
        def comparison = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))")
        def referenceSnapshot = snapshotH2(reference, UniqueConstraint)
        def comparisonSnapshot = snapshotH2(comparison, UniqueConstraint)

        when:
        def changes = generateChanges(referenceSnapshot, comparisonSnapshot)

        then:
        changes.findAll { it instanceof AddUniqueConstraintChange }*.constraintName*.toUpperCase() ==
                ["UQ_PERSON_FIRSTNAME"]
        changes.findAll { it instanceof CreateIndexChange }*.indexName*.toUpperCase() ==
                ["IDXNAME2"]
    }

    def "changelog drops a separately named same-column index when an unexpected unique constraint is dropped"() {
        given:
        def reference = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50))")
        def comparison = h2(
                "CREATE TABLE person (firstname VARCHAR(50), lastname VARCHAR(50), CONSTRAINT uq_person_firstname UNIQUE (firstname))",
                "CREATE INDEX idxName2 ON person(firstname)")
        def referenceSnapshot = snapshotH2(reference, UniqueConstraint)
        def comparisonSnapshot = snapshotH2(comparison, UniqueConstraint)

        when:
        def changes = generateChanges(referenceSnapshot, comparisonSnapshot)

        then:
        changes.findAll { it instanceof DropUniqueConstraintChange }*.constraintName*.toUpperCase() ==
                ["UQ_PERSON_FIRSTNAME"]
        changes.findAll { it instanceof DropIndexChange }*.indexName*.toUpperCase() ==
                ["IDXNAME2"]
    }

    def "snapshot lookup requires a name match for a named index"() {
        given:
        def database = new MySQLDatabase()
        def table = table()
        def existing = index("idxName1", table, "firstname")
        def snapshot = snapshotWith(database, [existing])
        def unnamed = new Index().setRelation(table)
        unnamed.addColumn(new Column("firstname"))

        expect:
        snapshot.get(index("idxName1", table, "firstname")).is(existing)
        snapshot.get(index("idxName2", table, "firstname")) == null
        snapshot.get(unnamed).is(existing)
    }

    def "cloning a snapshot by named index requires a name match"() {
        given:
        def database = new MySQLDatabase()
        def table = table()
        def existing = index("idxName1", table, "firstname")
        def snapshot = snapshotWith(database, [existing])

        when:
        def missingClone = snapshot.clone([index("idxName2", table, "firstname")] as DatabaseObject[])
        def existingClone = snapshot.clone([index("idxName1", table, "firstname")] as DatabaseObject[])

        then:
        missingClone.get(Index).isEmpty()
        existingClone.get(Index)*.name == ["idxName1"]
    }

    def "SnapshotGeneratorFactory has requires a name match for a named index"() {
        given:
        def handle = h2(
                "CREATE TABLE person (firstname VARCHAR(50))",
                "CREATE INDEX idxName1 ON person(firstname)")
        def table = new Table(handle.connection.catalog, "PUBLIC", "PERSON")
        def column = new Column("FIRSTNAME")

        when:
        def hasExisting = SnapshotGeneratorFactory.instance.has(
                new Index("IDXNAME1").setRelation(table).addColumn(column), handle.database)
        def hasOther = SnapshotGeneratorFactory.instance.has(
                new Index("IDXNAME2").setRelation(table).addColumn(column), handle.database)

        then:
        hasExisting
        !hasOther
    }

    def "missing unique constraint creates a named backing index absent from the target despite a same-column index"() {
        given:
        def table = table()
        def backingIndex = index("uq_person_firstname", table, "firstname")
        def uniqueConstraint = new UniqueConstraint(
                "uq_person_firstname", "cat", "sch", "person", new Column("firstname"))
                .setBackingIndex(backingIndex)
        def referenceDatabase = new H2Database()
        def comparisonDatabase = new OracleDatabase()
        def referenceSnapshot = snapshotWith(referenceDatabase, [])
        def comparisonSnapshot = snapshotWith(comparisonDatabase, [index("idxOther", table, "firstname")])
        def diffResult = new DiffResult(referenceSnapshot, comparisonSnapshot, new CompareControl())
        comparisonDatabase.set("diffResult", diffResult)
        def control = new DiffOutputControl()

        when:
        def changes = new MissingUniqueConstraintChangeGenerator().fixMissing(
                uniqueConstraint, control, referenceDatabase, comparisonDatabase, null)

        then:
        changes.findAll { it instanceof CreateIndexChange }*.indexName == ["uq_person_firstname"]
        changes.findAll { it instanceof AddUniqueConstraintChange }*.forIndexName == ["uq_person_firstname"]
    }

    def "diff matches fallback indexes deterministically regardless of snapshot iteration order"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def referenceIndex = index("idxReference", table(), "firstname")
        def comparisonIndexA = index("idxCompA", table(), "firstname")
        def comparisonIndexB = index("idxCompB", table(), "firstname")
        def referenceSnapshot = snapshotWithOrder(reference, [referenceIndex], [referenceIndex])
        def forwardComparison = snapshotWithOrder(
                comparison, [comparisonIndexA, comparisonIndexB], [comparisonIndexA, comparisonIndexB])
        def reverseComparison = snapshotWithOrder(
                comparison, [comparisonIndexA, comparisonIndexB], [comparisonIndexB, comparisonIndexA])

        when:
        def forwardResult = diff(referenceSnapshot, forwardComparison)
        def reverseResult = diff(referenceSnapshot, reverseComparison)

        then:
        forwardResult.unexpectedObjects.findAll { it instanceof Index }*.name == ["idxCompB"]
        reverseResult.unexpectedObjects.findAll { it instanceof Index }*.name == ["idxCompB"]
    }

    def "diff matches indexes across mapped schemas using schema comparisons"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def referenceTable = new Table("cat", "ref_schema", "person")
        def comparisonTable = new Table("cat", "cmp_schema", "person")
        def referenceSnapshot = snapshotWith(reference, [
                index("idxName1", referenceTable, "firstname"),
                index("idxName2", referenceTable, "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxName1", comparisonTable, "firstname")])
        def schemaComparison = new CompareControl.SchemaComparison(
                new CatalogAndSchema("cat", "ref_schema"),
                new CatalogAndSchema("cat", "cmp_schema"))
        def compareControl = new CompareControl(
                [schemaComparison] as CompareControl.SchemaComparison[],
                [Index] as Set)

        when:
        def result = new StandardDiffGenerator().compare(referenceSnapshot, comparisonSnapshot, compareControl)

        then:
        result.missingObjects.findAll { it instanceof Index }*.name == ["idxName2"]
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "diff matches indexes without schema names"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def table = new Table(null, null, "person")
        def referenceSnapshot = snapshotWith(reference, [
                index("idxName1", table, "firstname"),
                index("idxName2", table, "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxName1", table, "firstname")])
        def schemaComparison = new CompareControl.SchemaComparison(
                new CatalogAndSchema(null, null),
                new CatalogAndSchema(null, null))
        def compareControl = new CompareControl(
                [schemaComparison] as CompareControl.SchemaComparison[],
                [Index] as Set)

        when:
        def result = new StandardDiffGenerator().compare(referenceSnapshot, comparisonSnapshot, compareControl)

        then:
        result.missingObjects.findAll { it instanceof Index }*.name == ["idxName2"]
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "changelog distinguishes named same-column indexes in already handled tracking while keeping unnamed markers compatible"() {
        given:
        def table = table()
        def database = new MySQLDatabase()
        def named1 = index("idxName1", table, "firstname")
        def named2 = index("idxName2", table, "firstname")
        def unnamed = new Index().setRelation(table).addColumn(new Column("firstname"))
        def namedControl = new DiffOutputControl()
        namedControl.setAlreadyHandledMissing(named1)
        namedControl.setAlreadyHandledUnexpected(named1)
        namedControl.setAlreadyHandledChanged(named1)
        def unnamedControl = new DiffOutputControl()
        unnamedControl.setAlreadyHandledMissing(unnamed)
        unnamedControl.setAlreadyHandledUnexpected(unnamed)
        unnamedControl.setAlreadyHandledChanged(unnamed)

        expect:
        namedControl.alreadyHandledMissing(named1, database)
        namedControl.alreadyHandledUnexpected(named1, database)
        namedControl.alreadyHandledChanged(named1, database)
        !namedControl.alreadyHandledMissing(named2, database)
        !namedControl.alreadyHandledUnexpected(named2, database)
        !namedControl.alreadyHandledChanged(named2, database)
        unnamedControl.alreadyHandledMissing(named2, database)
        unnamedControl.alreadyHandledUnexpected(named2, database)
        unnamedControl.alreadyHandledChanged(named2, database)
    }

    def "snapshot lookup honors identifier case sensitivity for named indexes"() {
        given:
        def database = new MySQLDatabase()
        database.setCaseSensitive(caseSensitive)
        def table = table()
        def existing = index("idx", table, "firstname")
        def snapshot = snapshotWith(database, [existing])

        expect:
        snapshot.get(index("idx", table, "firstname")).is(existing)
        (snapshot.get(index("IDX", table, "firstname")) != null) == expectedMatch

        where:
        caseSensitive | expectedMatch
        true          | false
        false         | true
    }

    def "snapshot lookup distinguishes same-named indexes in different schemas"() {
        given:
        def database = new H2Database()
        def tableA = new Table("cat", "sch_a", "person")
        def tableB = new Table("cat", "sch_b", "person")
        def indexA = index("idxName1", tableA, "firstname")
        def indexB = index("idxName1", tableB, "firstname")
        def snapshot = new StandaloneIndexSnapshot(database, [indexB, indexA])
        snapshot.includeIndex(indexB)
        snapshot.includeIndex(indexA)

        expect:
        snapshot.get(Index).size() == 2
        snapshot.get(index("idxName1", new Table("cat", "sch_a", "person"), "firstname")).is(indexA)
        snapshot.get(index("idxName1", new Table("cat", "sch_b", "person"), "firstname")).is(indexB)
    }

    def "diff keeps legacy matching between named and unnamed same-column indexes"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def named = index("idxName1", table(), "firstname")
        def unnamed = new Index().setRelation(table()).addColumn(new Column("firstname"))
        def referenceSnapshot = snapshotWith(reference, [referenceIsNamed ? named : unnamed])
        def comparisonSnapshot = snapshotWith(comparison, [referenceIsNamed ? unnamed : named])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()

        where:
        referenceIsNamed << [true, false]
    }

    def "diff matches indexes across multiple schema comparisons without cross-schema matches"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def refTableA = new Table("cat", "ref_a", "person")
        def refTableB = new Table("cat", "ref_b", "person")
        def cmpTableA = new Table("cat", "cmp_a", "person")
        def cmpTableB = new Table("cat", "cmp_b", "person")
        def referenceSnapshot = snapshotWith(reference, [
                index("idxA1", refTableA, "firstname"),
                index("idxA2", refTableA, "firstname"),
                index("idxB1", refTableB, "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxA1", cmpTableA, "firstname"),
                index("idxB1", cmpTableB, "firstname")])
        def compareControl = new CompareControl(
                [new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "ref_a"), new CatalogAndSchema("cat", "cmp_a")),
                 new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "ref_b"), new CatalogAndSchema("cat", "cmp_b"))]
                        as CompareControl.SchemaComparison[],
                [Index] as Set)

        when:
        def result = new StandardDiffGenerator().compare(referenceSnapshot, comparisonSnapshot, compareControl)

        then:
        result.missingObjects.findAll { it instanceof Index }*.name == ["idxA2"]
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "diff matches each comparison index at most once when an unnamed reference index has a wildcard relation"() {
        given:
        // A shared snapshot id makes the comparator treat these synthetic objects as the same
        // index across relations, which is the only way two unnamed references on different
        // tables can both reach one comparison index.
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def tableA = new Table("cat", "sch", "a_table")
        def tableB = new Table("cat", "sch", "b_table")
        def referenceFirst = new Index().setRelation(tableA).addColumn(new Column("firstname"))
        referenceFirst.setSnapshotId("shared")
        def referenceSecond = new Index().setRelation(tableB)
        referenceSecond.setSnapshotId("shared")
        def comparisonIndex = new Index().setRelation(tableA)
        comparisonIndex.setSnapshotId("shared")
        def referenceSnapshot = snapshotWith(reference, [referenceFirst, referenceSecond])
        def comparisonSnapshot = snapshotWith(comparison, [comparisonIndex])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        referenceSnapshot.get(Index).size() == 2
        comparisonSnapshot.get(Index).size() == 1
        result.missingObjects.findAll { it instanceof Index }.size() == 1
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
    }

    def "diff matches a large set of same-column indexes without all-pairs matching"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def indexCount = 2000
        def referenceIndexes = (1..indexCount).collect {
            index(String.format("idxRef%05d", it), table(), "firstname")
        }
        def comparisonIndexes = (1..indexCount).collect {
            index(String.format("idxRef%05d", it), table(), "firstname")
        }.reverse()
        def referenceSnapshot = snapshotWith(reference, referenceIndexes)
        def comparisonSnapshot = snapshotWith(comparison, comparisonIndexes)

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "diff does not report a comparison index matched under another schema comparison as unexpected"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def refTableA = new Table("cat", "ref_a", "person")
        def refTableB = new Table("cat", "ref_b", "person")
        def cmpTableA = new Table("cat", "cmp_a", "person")
        def cmpTableUnderReferenceName = new Table("cat", "ref_a", "person")
        def referenceSnapshot = snapshotWith(reference, [
                index("idxRefA", refTableA, "firstname"),
                index("idxRefB", refTableB, "lastname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxRefA", cmpTableA, "firstname"),
                index("idxRefB", cmpTableUnderReferenceName, "lastname")])
        def compareControl = new CompareControl(
                [new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "ref_a"), new CatalogAndSchema("cat", "cmp_a")),
                 new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "ref_b"), new CatalogAndSchema("cat", "ref_a"))]
                        as CompareControl.SchemaComparison[],
                [Index] as Set)

        when:
        def result = new StandardDiffGenerator().compare(referenceSnapshot, comparisonSnapshot, compareControl)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "MySQL treats the catalog as the namespace even when schema aliases differ"() {
        given:
        def reference = new MySQLDatabase()
        def comparison = new MySQLDatabase()
        def refTableA = new Table("cat", "ref_a", "person")
        def refTableC = new Table("cat", "ref_c", "person")
        def cmpTableUnderRefAName = new Table("cat", "ref_a", "person")
        def referenceSnapshot = snapshotWith(reference, [
                index("idxShared", refTableA, "firstname"),
                index("idxOnlyReferenceC", refTableC, "lastname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxShared", cmpTableUnderRefAName, "firstname")])
        def compareControl = new CompareControl(
                [new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "ref_a"), new CatalogAndSchema("cat", "cmp_b")),
                 new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "ref_c"), new CatalogAndSchema("cat", "ref_a"))]
                        as CompareControl.SchemaComparison[],
                [Index] as Set)

        when:
        def result = new StandardDiffGenerator().compare(referenceSnapshot, comparisonSnapshot, compareControl)

        then:
        result.missingObjects.findAll { it instanceof Index }*.name == ["idxOnlyReferenceC"]
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "diff keeps reciprocal schema mappings from reporting a valid counterpart as unexpected"() {
        given:
        def reference = new H2Database()
        def comparison = new H2Database()
        def refTableA = new Table("cat", "a", "person")
        def refTableB = new Table("cat", "b", "person")
        def cmpTableA = new Table("cat", "a", "person")
        def cmpTableB = new Table("cat", "b", "person")
        def referenceSnapshot = snapshotWith(reference, [
                index("idxShared", refTableA, "firstname"),
                index("idxShared", refTableB, "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idxShared", cmpTableA, "firstname"),
                index("idxShared", cmpTableB, "firstname")])
        def compareControl = new CompareControl(
                [new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "a"), new CatalogAndSchema("cat", "b")),
                 new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "b"), new CatalogAndSchema("cat", "a"))]
                        as CompareControl.SchemaComparison[],
                [Index] as Set)

        when:
        def result = new StandardDiffGenerator().compare(referenceSnapshot, comparisonSnapshot, compareControl)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.isEmpty()
    }

    def "changelog emits changed indexes independently under reciprocal schema mappings"() {
        given:
        def reference = new H2Database()
        def comparison = new H2Database()
        def refTableA = new Table("cat", "a", "person")
        def refTableB = new Table("cat", "b", "person")
        def cmpTableA = new Table("cat", "a", "person")
        def cmpTableB = new Table("cat", "b", "person")
        def referenceSnapshot = snapshotWith(reference, [
                index("idx", refTableA, "ref_a"),
                index("idx", refTableB, "ref_b")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idx", cmpTableA, "cmp_a"),
                index("idx", cmpTableB, "cmp_b")])
        def schemaComparisons = [
                new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "a"), new CatalogAndSchema("cat", "b")),
                new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "b"), new CatalogAndSchema("cat", "a"))
        ] as CompareControl.SchemaComparison[]
        def compareControl = new CompareControl(schemaComparisons, [Index] as Set)
        def result = new StandardDiffGenerator().compare(referenceSnapshot, comparisonSnapshot, compareControl)
        def outputControl = new DiffOutputControl(false, true, false, schemaComparisons)

        when:
        def changes = new DiffToChangeLog(result, outputControl)
                .generateChangeSets()
                .collectMany { it.changes }

        then:
        result.changedObjects.keySet().findAll { it instanceof Index }*.schema*.name as Set == ["a", "b"] as Set
        changes.findAll { it instanceof DropIndexChange }.size() == 2
        changes.findAll { it instanceof DropIndexChange }*.schemaName as Set == ["a", "b"] as Set
        changes.findAll { it instanceof CreateIndexChange }*.columns*.name.flatten() as Set ==
                ["ref_a", "ref_b"] as Set
        changes.findAll { it instanceof CreateIndexChange }*.schemaName as Set == ["a", "b"] as Set
    }

    def "diff detects changed comparison index under reciprocal schema mappings"() {
        given:
        def reference = new H2Database()
        def comparison = new H2Database()
        def refTableA = new Table("cat", "a", "person")
        def refTableB = new Table("cat", "b", "person")
        def cmpTableA = new Table("cat", "a", "person")
        def cmpTableB = new Table("cat", "b", "person")
        def referenceSnapshot = snapshotWith(reference, [
                index("idx", refTableA, "firstname"),
                index("idx", refTableB, "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idx", cmpTableA, "firstname"),
                index("idx", cmpTableB, "lastname")])
        def schemaComparisons = [
                new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "a"), new CatalogAndSchema("cat", "b")),
                new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "b"), new CatalogAndSchema("cat", "a"))
        ] as CompareControl.SchemaComparison[]
        def compareControl = new CompareControl(schemaComparisons, [Index] as Set)

        when:
        def result = new StandardDiffGenerator().compare(referenceSnapshot, comparisonSnapshot, compareControl)
        def changes = new DiffToChangeLog(result, new DiffOutputControl(false, true, false, schemaComparisons))
                .generateChangeSets()
                .collectMany { it.changes }

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.keySet().findAll { it instanceof Index }*.schema*.name == ["a"]
        def columnsDifference = result.changedObjects.values().first().getDifference("columns")
        columnsDifference.referenceValue*.name == ["firstname"]
        columnsDifference.comparedValue*.name == ["lastname"]
        changes.findAll { it instanceof DropIndexChange }.size() == 1
        changes.findAll { it instanceof DropIndexChange }*.schemaName == ["b"]
        changes.findAll { it instanceof CreateIndexChange }*.columns*.name.flatten() == ["firstname"]
        changes.findAll { it instanceof CreateIndexChange }*.schemaName == ["b"]
    }

    def "changelog targets the comparison schema for a changed index under a single schema mapping"() {
        given:
        def reference = new H2Database()
        def comparison = new H2Database()
        def refTable = new Table("cat", "a", "person")
        def cmpTable = new Table("cat", "b", "person")
        def referenceSnapshot = snapshotWith(reference, [
                index("idx", refTable, "firstname")])
        def comparisonSnapshot = snapshotWith(comparison, [
                index("idx", cmpTable, "lastname")])
        def schemaComparisons = [
                new CompareControl.SchemaComparison(
                        new CatalogAndSchema("cat", "a"), new CatalogAndSchema("cat", "b"))
        ] as CompareControl.SchemaComparison[]
        def compareControl = new CompareControl(schemaComparisons, [Index] as Set)

        when:
        def result = new StandardDiffGenerator().compare(referenceSnapshot, comparisonSnapshot, compareControl)
        def changes = new DiffToChangeLog(result, new DiffOutputControl(false, true, false, schemaComparisons))
                .generateChangeSets()
                .collectMany { it.changes }

        then:
        result.changedObjects.keySet().findAll { it instanceof Index }*.schema*.name == ["a"]
        changes.findAll { it instanceof DropIndexChange }*.schemaName == ["b"]
        changes.findAll { it instanceof CreateIndexChange }*.schemaName == ["b"]
    }

    def "an index outside the mapped comparison schema cannot authorize a drop (constraint: #backed)"() {
        given:
        def desired = index("idx", new Table("cat", "a", "person"), "firstname").setUnique(true)
        def unrelated = index("idx", new Table("cat", "a", "person"), "lastname").setUnique(true)
        if (backed) {
            [desired, unrelated].each { idx ->
                def constraint = new UniqueConstraint().setName("uq").setRelation(idx.relation)
                constraint.setColumns(idx.columns)
                constraint.setBackingIndex(idx)
                idx.relation.uniqueConstraints.add(constraint)
            }
        }
        def reference = snapshotWith(new H2Database(), [desired])
        def comparison = snapshotWith(new H2Database(), [unrelated])
        def control = new CompareControl(["cat.a", "cat.b"] as String[], [Index] as Set)

        when:
        def result = new StandardDiffGenerator().compare(reference, comparison, control)
        def changes = new DiffToChangeLog(result, new DiffOutputControl(false, true, false, control.schemaComparisons))
                .generateChangeSets().collectMany { it.changes }

        then: "only the index missing from b is created, even when a has a same-named backing index"
        result.missingObjects*.name == ["idx"]
        result.changedObjects.isEmpty()
        result.unexpectedObjects.isEmpty()
        changes*.class == [CreateIndexChange]
        changes[0].schemaName == "b"
        changes[0].unique

        where:
        backed << [false, true]
    }

    def "chained mappings #sources to #targets keep unique indexes in their own schemas (existing: #existing)"() {
        given: "C maps to A and already matches; A maps to B"
        def reference = h2("CREATE SCHEMA A", "CREATE SCHEMA C",
                "CREATE TABLE A.person (firstname INT, lastname INT)",
                "CREATE TABLE C.person (firstname INT, lastname INT)",
                "CREATE UNIQUE INDEX A.idx ON A.person(firstname)",
                "CREATE UNIQUE INDEX C.idx ON C.person(lastname)")
        def comparison = h2("CREATE SCHEMA A", "CREATE SCHEMA B",
                "CREATE TABLE A.person (firstname INT, lastname INT)",
                "CREATE TABLE B.person (firstname INT, lastname INT)",
                "CREATE UNIQUE INDEX A.idx ON A.person(lastname)")
        if (existing) {
            comparison.connection.createStatement().withCloseable {
                it.execute("CREATE UNIQUE INDEX B.idx ON B.person(lastname)")
            }
        }
        def desired = snapshotSchemas(reference, "A", "C")
        // The CLI resolves both sides' schema arguments using the target database.
        def mappings = CompareControl.computeSchemas(targets, sources, null, null, null, null, null,
                comparison.database).finalSchemaComparisons
        def control = new CompareControl(mappings, [Index] as Set)
        def output = new DiffOutputControl(false, true, false, mappings)
        mappings.each { output.addIncludedSchema(it.referenceSchema).addIncludedSchema(it.comparisonSchema) }
        def generator = new StandardDiffGenerator()

        when:
        def result = generator.compare(desired, snapshotSchemas(comparison, "A", "B"), control)
        def changes = new DiffToChangeLog(result, output).generateChangeSets().collectMany { it.changes }

        then:
        result.unexpectedObjects.isEmpty()
        (existing ? result.changedObjects.keySet() : result.missingObjects)*.schema*.name == ["A"]
        changes*.class == (existing ? [DropIndexChange, CreateIndexChange] : [CreateIndexChange])
        changes.every { it.schemaName == "B" }
        changes.last().columns*.name == ["FIRSTNAME"]
        changes.last().unique

        when: "apply the generated statements to the comparison database"
        changes.each { comparison.database.execute(it.generateStatements(comparison.database), []) }
        def actual = snapshotSchemas(comparison, "A", "B")

        then: "both unique indexes still exist and a fresh diff is clean"
        actual.get(Index).findAll { it.isUnique() }.collectEntries { [(it.schema.name): it.columns*.name] } ==
                [A: ["LASTNAME"], B: ["FIRSTNAME"]]
        generator.compare(desired, actual, control).areEqual()

        where:
        sources | targets | existing
        "A,C"   | "B,A"   | true
        "C,A"   | "A,B"   | true
        "A,C"   | "B,A"   | false
        "C,A"   | "A,B"   | false
    }

    def "one reference index reconciles each target independently (A: #first, B: #second)"() {
        given:
        def reference = h2("CREATE SCHEMA R", "CREATE TABLE R.person (firstname INT, lastname INT)",
                "CREATE UNIQUE INDEX R.idx ON R.person(firstname)")
        def comparison = h2("CREATE SCHEMA A", "CREATE SCHEMA B",
                "CREATE TABLE A.person (firstname INT, lastname INT)",
                "CREATE TABLE B.person (firstname INT, lastname INT)")
        comparison.connection.createStatement().withCloseable { statement ->
            [A: first, B: second].each { schema, column ->
                if (column) {
                    statement.execute("CREATE UNIQUE INDEX ${schema}.idx ON ${schema}.person(${column})")
                }
            }
        }
        def desired = snapshotSchemas(reference, "R")
        def control = new CompareControl(["R,R", "A,B"] as String[], [Index] as Set)
        def generator = new StandardDiffGenerator()

        when:
        def result = generator.compare(desired, snapshotSchemas(comparison, "A", "B"), control)
        def output = new DiffOutputControl(false, true, false, control.schemaComparisons)
        def changes = new DiffToChangeLog(result, output).generateChangeSets().collectMany { it.changes }

        then:
        result.unexpectedObjects.isEmpty()
        result.changedObjects.values()*.comparisonObject*.schema*.name.sort() == drops
        result.missingObjects.size() == creates.size() - drops.size()
        changes.findAll { it instanceof DropIndexChange }*.schemaName.sort() == drops
        changes.findAll { it instanceof CreateIndexChange }*.schemaName.sort() == creates

        when:
        changes.each { comparison.database.execute(it.generateStatements(comparison.database), []) }
        def actual = snapshotSchemas(comparison, "A", "B")

        then:
        desired.get(Index)*.schema*.name == ["R"]
        actual.get(Index).findAll { it.isUnique() }.collectEntries { [(it.schema.name): it.columns*.name] } ==
                [A: ["FIRSTNAME"], B: ["FIRSTNAME"]]
        generator.compare(desired, actual, control).areEqual()

        where:
        first       | second     | drops      | creates
        "firstname" | null       | []         | ["B"]
        "lastname"  | "lastname" | ["A", "B"] | ["A", "B"]
        "lastname"  | null       | ["A"]      | ["A", "B"]
        null        | null       | []         | ["A", "B"]
    }

    def "only a reference schema mapped to the comparison index can prevent a drop"() {
        given:
        def reference = snapshotWith(new H2Database(), [index("idx", new Table(null, "a", "person"), "firstname")])
        def comparison = snapshotWith(new H2Database(), ["a", "b"].collect {
            index("idx", new Table(null, it, "person"), "firstname")
        })
        def control = new CompareControl(["a,c", "b,a"] as String[], [Index] as Set)

        when:
        def result = new StandardDiffGenerator().compare(reference, comparison, control)
        def changes = new DiffToChangeLog(result, new DiffOutputControl(false, true, false, control.schemaComparisons))
                .generateChangeSets().collectMany { it.changes }

        then: "reference a matches comparison b; reference c has no index for comparison a"
        result.unexpectedObjects*.schema*.name == ["a"]
        changes*.class == [DropIndexChange]
        changes[0].schemaName == "a"
    }

    def "diffChangelog scopes surplus index drops to the mapped schema (includeSchema: #includeSchema)"(@TempDir File dir, Boolean includeSchema) {
        given:
        def reference = h2("CREATE TABLE person (id INT, a INT, b INT, c INT)",
                "CREATE INDEX idx ON person(id)", "CREATE INDEX edited ON person(b)",
                "CREATE INDEX missing ON person(c)")
        def comparison = h2("CREATE SCHEMA B", "CREATE TABLE B.person (id INT, a INT, b INT, c INT)",
                "CREATE INDEX B.idx ON B.person(id)", "CREATE INDEX B.extra ON B.person(id)",
                "CREATE INDEX B.edited ON B.person(a)",
                "CREATE TABLE person (id INT, a INT, b INT, c INT)",
                "CREATE UNIQUE INDEX extra ON person(id)", "CREATE UNIQUE INDEX edited ON person(a)")
        def file = new File(dir, "indexes.xml")

        when:
        def command = new CommandScope("diffChangelog")
                .addArgumentValue("referenceUrl", reference.connection.metaData.URL)
                .addArgumentValue("referenceUsername", "sa")
                .addArgumentValue("url", comparison.connection.metaData.URL)
                .addArgumentValue("username", "sa")
                .addArgumentValue("referenceSchemas", "PUBLIC")
                .addArgumentValue("schemas", "B")
                .addArgumentValue("diffTypes", "indexes")
                .addArgumentValue("changelogFile", file.absolutePath)
        if (includeSchema != null) {
            command.addArgumentValue("includeSchema", includeSchema)
        }
        command.execute()
        def changes = new DirectoryResourceAccessor(dir).withCloseable { resources ->
            ChangeLogParserFactory.instance.getParser(file.name, resources)
                    .parse(file.name, new ChangeLogParameters(), resources).changeSets.collectMany { it.changes }
        }
        if (includeSchema == false) {
            // An explicitly portable changelog is applied with B as the deployment default.
            comparison.database.defaultSchemaName = "B"
            comparison.connection.schema = "B"
        }
        changes.each { comparison.database.execute(it.generateStatements(comparison.database), []) }
        def remaining = snapshotSchemas(comparison, "PUBLIC", "B").get(Index)

        then:
        changes.findAll { it instanceof DropIndexChange }*.indexName.sort() == ["EDITED", "EXTRA"]
        changes.findAll { it instanceof CreateIndexChange }*.indexName.sort() == ["EDITED", "MISSING"]
        changes.findAll { it instanceof DropIndexChange }.every {
            it.schemaName == (includeSchema == false ? null : "B")
        }
        remaining.findAll { it.schema.name == "B" }.collectEntries { [(it.name): it.columns*.name] } ==
                [IDX: ["ID"], EDITED: ["B"], MISSING: ["C"]]
        remaining.find { it.schema.name == "PUBLIC" && it.name == "EXTRA" }?.isUnique()
        remaining.find { it.schema.name == "PUBLIC" && it.name == "EDITED" }?.isUnique()

        where:
        includeSchema << [null, false, true]
    }

    def "a missing index follows its missing table's destination (includeSchema: #includeSchema)"(@TempDir File dir, Boolean includeSchema) {
        given:
        def reference = h2("CREATE TABLE person (id INT)", "CREATE INDEX idx ON person(id)")
        def comparison = h2("CREATE SCHEMA B")
        def file = new File(dir, "missing-table.xml")

        when:
        def command = new CommandScope("diffChangelog")
                .addArgumentValue("referenceUrl", reference.connection.metaData.URL)
                .addArgumentValue("referenceUsername", "sa")
                .addArgumentValue("url", comparison.connection.metaData.URL)
                .addArgumentValue("username", "sa")
                .addArgumentValue("referenceSchemas", "PUBLIC")
                .addArgumentValue("schemas", "B")
                .addArgumentValue("changelogFile", file.absolutePath)
        if (includeSchema != null) {
            command.addArgumentValue("includeSchema", includeSchema)
        }
        command.execute()
        def changes = new DirectoryResourceAccessor(dir).withCloseable { resources ->
            ChangeLogParserFactory.instance.getParser(file.name, resources)
                    .parse(file.name, new ChangeLogParameters(), resources).changeSets.collectMany { it.changes }
        }
        def table = changes.find { it instanceof CreateTableChange }
        def index = changes.find { it instanceof CreateIndexChange }

        then: "the table and its index share one destination"
        table != null
        index != null
        table.schemaName == index.schemaName
        table.schemaName == (includeSchema == false ? null : "B")

        when: "apply on the comparison connection, whose default schema is PUBLIC"
        changes.each { comparison.database.execute(it.generateStatements(comparison.database), []) }
        def appliedSchema = includeSchema == false ? "PUBLIC" : "B"

        then: "the index can be created on the table just created"
        snapshotSchemas(comparison, appliedSchema).get(Index)*.name == ["IDX"]

        where:
        includeSchema << [null, false, true]
    }

    def "a missing table from another mapping does not unqualify an index on an existing table"(@TempDir File dir) {
        given: "A maps to B and B maps to C; A.person is missing while B.person matches C.person"
        def reference = h2("CREATE SCHEMA A", "CREATE SCHEMA B",
                "CREATE TABLE A.person (id INT)",
                "CREATE TABLE B.person (id INT)", "CREATE INDEX idx ON B.person(id)")
        def comparison = h2("CREATE SCHEMA B", "CREATE SCHEMA C", "CREATE TABLE C.person (id INT)")
        def file = new File(dir, "chained-missing.xml")

        when:
        new CommandScope("diffChangelog")
                .addArgumentValue("referenceUrl", reference.connection.metaData.URL)
                .addArgumentValue("referenceUsername", "sa")
                .addArgumentValue("url", comparison.connection.metaData.URL)
                .addArgumentValue("username", "sa")
                .addArgumentValue("referenceSchemas", "A,B")
                .addArgumentValue("schemas", "B,C")
                .addArgumentValue("changelogFile", file.absolutePath).execute()
        def changes = new DirectoryResourceAccessor(dir).withCloseable { resources ->
            ChangeLogParserFactory.instance.getParser(file.name, resources)
                    .parse(file.name, new ChangeLogParameters(), resources).changeSets.collectMany { it.changes }
        }
        def index = changes.find { it instanceof CreateIndexChange }

        then: "A missing table under another mapping does not remove the existing table's qualification"
        index.schemaName == "C"

        when: "apply the changelog on the comparison connection, whose default schema is PUBLIC"
        changes.each { comparison.database.execute(it.generateStatements(comparison.database), []) }

        then: "the index was created on C.person, not on the newly created PUBLIC.person"
        snapshotSchemas(comparison, "C").get(Index)*.name == ["IDX"]
        snapshotSchemas(comparison, "PUBLIC").get(Index).isEmpty()
    }

    def "a target-keyed missing index is created once with its missing table (includeSchema: #includeSchema)"(@TempDir File dir, Boolean includeSchema) {
        given: "R maps to A and B, and neither target has person"
        def reference = h2("CREATE SCHEMA R", "CREATE TABLE R.person (id INT)", "CREATE INDEX idx ON R.person(id)")
        def comparison = h2("CREATE SCHEMA A", "CREATE SCHEMA B")
        def file = new File(dir, "target-missing.xml")

        when:
        def command = new CommandScope("diffChangelog")
                .addArgumentValue("referenceUrl", reference.connection.metaData.URL)
                .addArgumentValue("referenceUsername", "sa")
                .addArgumentValue("url", comparison.connection.metaData.URL)
                .addArgumentValue("username", "sa")
                .addArgumentValue("referenceSchemas", "R,R")
                .addArgumentValue("schemas", "A,B")
                .addArgumentValue("changelogFile", file.absolutePath)
        if (includeSchema != null) {
            command.addArgumentValue("includeSchema", includeSchema)
        }
        command.execute()
        def changes = new DirectoryResourceAccessor(dir).withCloseable { resources ->
            ChangeLogParserFactory.instance.getParser(file.name, resources)
                    .parse(file.name, new ChangeLogParameters(), resources).changeSets.collectMany { it.changes }
        }
        def table = changes.find { it instanceof CreateTableChange }
        def creates = changes.findAll { it instanceof CreateIndexChange }

        then: "the index and its table share one destination"
        table != null
        creates.size() == 1
        table.schemaName == creates[0].schemaName
        creates[0].schemaName == (includeSchema == false ? null : "B")

        when: "apply on the comparison connection, whose default schema is PUBLIC"
        changes.each { comparison.database.execute(it.generateStatements(comparison.database), []) }
        def appliedSchema = includeSchema == false ? "PUBLIC" : "B"

        then:
        snapshotSchemas(comparison, appliedSchema).get(Index)*.name == ["IDX"]

        where:
        includeSchema << [null, false, true]
    }

    def "an index-only comparison keeps each selected target when its table is absent"(@TempDir File dir) {
        given: "R maps to A, B and C; only A has person and idx"
        def reference = h2("CREATE SCHEMA R", "CREATE TABLE R.person (id INT)", "CREATE INDEX idx ON R.person(id)")
        def comparison = h2("CREATE SCHEMA A", "CREATE SCHEMA B", "CREATE SCHEMA C",
                "CREATE TABLE A.person (id INT)", "CREATE INDEX A.idx ON A.person(id)")
        def file = new File(dir, "index-only.xml")

        when:
        new CommandScope("diffChangelog")
                .addArgumentValue("referenceUrl", reference.connection.metaData.URL)
                .addArgumentValue("referenceUsername", "sa")
                .addArgumentValue("url", comparison.connection.metaData.URL)
                .addArgumentValue("username", "sa")
                .addArgumentValue("referenceSchemas", "R,R,R")
                .addArgumentValue("schemas", "A,B,C")
                .addArgumentValue("diffTypes", "indexes")
                .addArgumentValue("changelogFile", file.absolutePath).execute()
        def changes = new DirectoryResourceAccessor(dir).withCloseable { resources ->
            ChangeLogParserFactory.instance.getParser(file.name, resources)
                    .parse(file.name, new ChangeLogParameters(), resources).changeSets.collectMany { it.changes }
        }

        then: "each missing target is kept instead of redirecting to the target that already has the index"
        changes.findAll { it instanceof CreateIndexChange }*.schemaName == ["B", "C"]
    }

    def "an index-only comparison keeps every target when no table is compared"(@TempDir File dir) {
        given: "R maps to A and B, and neither target has person"
        def reference = h2("CREATE SCHEMA R", "CREATE TABLE R.person (id INT)", "CREATE INDEX idx ON R.person(id)")
        def comparison = h2("CREATE SCHEMA A", "CREATE SCHEMA B")
        def file = new File(dir, "index-only-both.xml")

        when:
        new CommandScope("diffChangelog")
                .addArgumentValue("referenceUrl", reference.connection.metaData.URL)
                .addArgumentValue("referenceUsername", "sa")
                .addArgumentValue("url", comparison.connection.metaData.URL)
                .addArgumentValue("username", "sa")
                .addArgumentValue("referenceSchemas", "R,R")
                .addArgumentValue("schemas", "A,B")
                .addArgumentValue("diffTypes", "indexes")
                .addArgumentValue("changelogFile", file.absolutePath).execute()
        def changes = new DirectoryResourceAccessor(dir).withCloseable { resources ->
            ChangeLogParserFactory.instance.getParser(file.name, resources)
                    .parse(file.name, new ChangeLogParameters(), resources).changeSets.collectMany { it.changes }
        }

        then: "no table result exists to consolidate on, so each target keeps its index"
        changes.findAll { it instanceof CreateIndexChange }*.schemaName == ["A", "B"]
    }

    def "a missing index and its table use the forward mapping when another mapping reverses it"(@TempDir File dir) {
        given: "R maps to A and X maps back to R"
        def reference = h2("CREATE SCHEMA R", "CREATE SCHEMA X",
                "CREATE TABLE R.person (id INT)", "CREATE INDEX idx ON R.person(id)")
        def comparison = h2("CREATE SCHEMA A", "CREATE SCHEMA R")
        def file = new File(dir, "converted-table.xml")

        when:
        new CommandScope("diffChangelog")
                .addArgumentValue("referenceUrl", reference.connection.metaData.URL)
                .addArgumentValue("referenceUsername", "sa")
                .addArgumentValue("url", comparison.connection.metaData.URL)
                .addArgumentValue("username", "sa")
                .addArgumentValue("referenceSchemas", "R,X")
                .addArgumentValue("schemas", "A,R")
                .addArgumentValue("includeSchema", true)
                .addArgumentValue("changelogFile", file.absolutePath).execute()
        def changes = new DirectoryResourceAccessor(dir).withCloseable { resources ->
            ChangeLogParserFactory.instance.getParser(file.name, resources)
                    .parse(file.name, new ChangeLogParameters(), resources).changeSets.collectMany { it.changes }
        }
        changes.each { comparison.database.execute(it.generateStatements(comparison.database), []) }

        then: "both use the comparison target of R and the changelog applies"
        changes.find { it instanceof CreateTableChange }.schemaName == "A"
        changes.find { it instanceof CreateIndexChange }.schemaName == "A"
        snapshotSchemas(comparison, "A").get(Index)*.name == ["IDX"]
    }

    def "a missing table's unique constraint targets the table destination (includeSchema: #includeSchema)"(@TempDir File dir, Boolean includeSchema) {
        given:
        def reference = h2("CREATE TABLE person (id INT)",
                "ALTER TABLE person ADD CONSTRAINT uq_person UNIQUE (id)")
        def comparison = h2("CREATE SCHEMA B")
        def file = new File(dir, "missing-constraint.xml")

        when:
        def command = new CommandScope("diffChangelog")
                .addArgumentValue("referenceUrl", reference.connection.metaData.URL)
                .addArgumentValue("referenceUsername", "sa")
                .addArgumentValue("url", comparison.connection.metaData.URL)
                .addArgumentValue("username", "sa")
                .addArgumentValue("referenceSchemas", "PUBLIC")
                .addArgumentValue("schemas", "B")
                .addArgumentValue("changelogFile", file.absolutePath)
        if (includeSchema != null) {
            command.addArgumentValue("includeSchema", includeSchema)
        }
        command.execute()
        def changes = new DirectoryResourceAccessor(dir).withCloseable { resources ->
            ChangeLogParserFactory.instance.getParser(file.name, resources)
                    .parse(file.name, new ChangeLogParameters(), resources).changeSets.collectMany { it.changes }
        }
        def table = changes.find { it instanceof CreateTableChange }
        def constraint = changes.find { it instanceof AddUniqueConstraintChange }

        then: "the constraint is added where the table is created"
        table != null
        constraint != null
        table.schemaName == constraint.schemaName
        constraint.schemaName == (includeSchema == false ? null : "B")

        when: "apply on the comparison connection, whose default schema is PUBLIC"
        changes.each { comparison.database.execute(it.generateStatements(comparison.database), []) }
        def appliedSchema = includeSchema == false ? "PUBLIC" : "B"

        then:
        comparison.connection.createStatement().withCloseable { statement ->
            def result = statement.executeQuery("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS " +
                    "WHERE TABLE_SCHEMA = '${appliedSchema}' AND CONSTRAINT_NAME = 'UQ_PERSON'")
            result.next()
            result.getInt(1) == 1
        }

        where:
        includeSchema << [null, false, true]
    }

    def "generated inserts follow the missing table destination"(@TempDir File dir) {
        given:
        def reference = h2("CREATE TABLE person (id INT)", "INSERT INTO person VALUES (1)")
        def comparison = h2("CREATE SCHEMA B")
        def file = new File(dir, "data.xml")

        when:
        new CommandScope("diffChangelog")
                .addArgumentValue("referenceUrl", reference.connection.metaData.URL)
                .addArgumentValue("referenceUsername", "sa")
                .addArgumentValue("url", comparison.connection.metaData.URL)
                .addArgumentValue("username", "sa")
                .addArgumentValue("referenceSchemas", "PUBLIC")
                .addArgumentValue("schemas", "B")
                .addArgumentValue("diffTypes", "tables,columns,data")
                .addArgumentValue("changelogFile", file.absolutePath).execute()
        def changes = new DirectoryResourceAccessor(dir).withCloseable { resources ->
            ChangeLogParserFactory.instance.getParser(file.name, resources)
                    .parse(file.name, new ChangeLogParameters(), resources).changeSets.collectMany { it.changes }
        }
        def insert = changes.find { it instanceof InsertDataChange }

        then: "the insert addresses the table that was just created"
        insert != null
        insert.schemaName == "B"

        when: "apply on the comparison connection, whose default schema is PUBLIC"
        changes.each { comparison.database.execute(it.generateStatements(comparison.database), []) }

        then:
        comparison.connection.createStatement().withCloseable { statement ->
            def result = statement.executeQuery("SELECT COUNT(*) FROM B.PERSON")
            result.next()
            result.getInt(1) == 1
        }
    }

    def "a target-keyed index is not resolved through the mapping a second time"() {
        given:
        def h2 = new H2Database()
        def mappings = [
                new CompareControl.SchemaComparison(new CatalogAndSchema(null, "A"), new CatalogAndSchema(null, "B")),
                new CompareControl.SchemaComparison(new CatalogAndSchema(null, "B"), new CatalogAndSchema(null, "C"))
        ] as CompareControl.SchemaComparison[]
        def control = new DiffOutputControl(false, false, false, mappings)
        def backing = index("idx", new Table(null, "A", "person"), "id")

        when:
        def target = IndexTarget.inSchema(backing, new Schema(null, "B"))
        def resolved = control.resolveSchema(target.schema, IndexTarget.getSchema(target), h2, h2)

        then: "the pinned destination wins over the B to C mapping"
        resolved.name == "B"
        backing.schema.name == "A"
    }

    def "schema-qualified missing indexes use the comparison database default when mapping defaults"() {
        given:
        def reference = h2("CREATE TABLE person (firstname INT)", "CREATE INDEX idx ON person(firstname)")
        def comparison = h2("CREATE TABLE person (firstname INT)")
        def control = new CompareControl([Index] as Set)
        def result = new StandardDiffGenerator().compare(snapshotH2(reference), snapshotH2(comparison), control)

        when:
        def changes = new DiffToChangeLog(result, new DiffOutputControl(true, true, false, control.schemaComparisons))
                .generateChangeSets().collectMany { it.changes }

        then:
        changes*.class == [CreateIndexChange]
        changes[0].schemaName == comparison.database.defaultSchemaName
        changes[0].catalogName == comparison.database.defaultCatalogName
    }

    def "a MySQL index in the reference catalog cannot replace a missing index in the target catalog"() {
        given:
        def reference = snapshotWith(new MySQLDatabase(), [index("idx", new Table("a", null, "person"), "firstname")])
        def comparison = snapshotWith(new MySQLDatabase(), [index("idx", new Table("a", null, "person"), "lastname")])
        def mappings = [new CompareControl.SchemaComparison(
                new CatalogAndSchema("a", null), new CatalogAndSchema("b", null))] as CompareControl.SchemaComparison[]

        when:
        def result = new StandardDiffGenerator().compare(reference, comparison, new CompareControl(mappings, [Index] as Set))
        def changes = new DiffToChangeLog(result, new DiffOutputControl(true, false, false, mappings))
                .generateChangeSets().collectMany { it.changes }

        then:
        changes*.class == [CreateIndexChange]
        changes[0].catalogName == "b"
    }

    def "diff matches H2 index names using database identifier normalization"() {
        given:
        def database = new H2Database()
        def referenceSnapshot = snapshotWith(database, [
                index("IDX", table(), "firstname").setUnique(false)])
        def comparisonSnapshot = snapshotWith(database, [
                index("\u0131dx", table(), "lastname").setUnique(true)])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.keySet().findAll { it instanceof Index }*.name == ["IDX"]
    }

    def "snapshot lookup matches relation-less H2 index names using database identifier normalization"() {
        given:
        def database = new H2Database()
        def existing = index("IDX", table(), "firstname")
        def snapshot = snapshotWith(database, [existing])

        expect:
        snapshot.get(new Index("\u0131dx")).is(existing)
    }

    def "snapshot lookup matches H2 index names using database identifier normalization"() {
        given:
        def database = new H2Database()
        def table = table()
        def existing = index("IDX", table, "firstname")
        def snapshot = snapshotWith(database, [existing])

        expect:
        snapshot.get(index("\u0131dx", table, "firstname")).is(existing)
    }

    def "diff matches case-insensitive MSSQL index names using a compatible case-folded key for #name"() {
        given:
        def reference = new MSSQLDatabase()
        reference.setCaseSensitive(false)
        def comparison = new MSSQLDatabase()
        comparison.setCaseSensitive(false)
        def referenceSnapshot = snapshotWith(reference, [
                index(name, table(), "firstname").setUnique(false)])
        def comparisonSnapshot = snapshotWith(comparison, [
                index(other, table(), "lastname").setUnique(true)])

        when:
        def result = diff(referenceSnapshot, comparisonSnapshot)

        then:
        result.missingObjects.findAll { it instanceof Index }.isEmpty()
        result.unexpectedObjects.findAll { it instanceof Index }.isEmpty()
        result.changedObjects.keySet().findAll { it instanceof Index }*.name == [name]

        where:
        name                | other
        "\u0130DX"          | "idx"
        "IDX\uD801\uDC00"   | "idx\uD801\uDC28" // Deseret capital/small long I
    }

    def "snapshot lookup matches case-insensitive MSSQL index names using a compatible case-folded key"() {
        given:
        def database = new MSSQLDatabase()
        database.setCaseSensitive(false)
        def table = table()
        def existing = index("\u0130DX", table, "firstname")
        def snapshot = snapshotWith(database, [existing])

        expect:
        snapshot.get(index("idx", table, "firstname")).is(existing)
    }

    def "already handled tracking matches case-insensitive MSSQL index names using a compatible case-folded key"() {
        given:
        def database = new MSSQLDatabase()
        database.setCaseSensitive(false)
        def table = table()
        def handled = index("\u0130DX", table, "firstname")
        def lookup = index("idx", table, "firstname")
        def control = new DiffOutputControl()
        control.setAlreadyHandledMissing(handled)
        control.setAlreadyHandledUnexpected(handled)
        control.setAlreadyHandledChanged(handled)

        expect:
        control.alreadyHandledMissing(lookup, database)
        control.alreadyHandledUnexpected(lookup, database)
        control.alreadyHandledChanged(lookup, database)
        !control.alreadyHandledMissing(index("idxOther", table, "firstname"), database)
    }

    def "already handled tracking applies database identifier normalization beyond simple case folding"() {
        given:
        def database = new H2Database()
        def table = table()
        def handled = index("\u00df", table, "firstname")
        def lookup = index("SS", table, "firstname")
        def control = new DiffOutputControl()
        control.setAlreadyHandledMissing(handled)
        control.setAlreadyHandledUnexpected(handled)
        control.setAlreadyHandledChanged(handled)

        expect:
        control.alreadyHandledMissing(lookup, database)
        control.alreadyHandledUnexpected(lookup, database)
        control.alreadyHandledChanged(lookup, database)
        !control.alreadyHandledMissing(index("SSX", table, "firstname"), database)
    }

    def "snapshot lookup finds a stored index renamed after it was added"() {
        given:
        def database = new MySQLDatabase()
        def table = table()
        def existing = index("idxBeforeRename", table, "firstname")
        def snapshot = snapshotWith(database, [existing])

        when:
        existing.setName("idxAfterRename")

        then:
        snapshot.get(index("idxAfterRename", table, "firstname")).is(existing)
        snapshot.get(index("idxBeforeRename", table, "firstname")) == null
    }

    def "snapshot lookup finds a renamed index from a relation-less example"() {
        given:
        def database = new MySQLDatabase()
        def table = table()
        def existing = index("idxBeforeRename", table, "firstname")
        def snapshot = snapshotWith(database, [existing])

        when:
        existing.setName("idxAfterRename")

        then:
        snapshot.get(new Index("idxAfterRename")).is(existing)
        snapshot.get(new Index("idxBeforeRename")) == null
    }

    def "snapshot lookup restricts named index candidates to the example class"() {
        given:
        def database = new MySQLDatabase()
        def table = table()
        def base = index("idxName1", table, "firstname")
        def baseSnapshot = snapshotWith(database, [base])
        def custom = new CustomIndex("idxName1")
        custom.setRelation(table)
        custom.addColumn(new Column("firstname"))
        def customSnapshot = snapshotWith(database, [custom])
        def customLookup = new CustomIndex("idxName1")
        customLookup.setRelation(table)
        customLookup.addColumn(new Column("firstname"))

        expect:
        baseSnapshot.get(customLookup) == null
        customSnapshot.get(customLookup).is(custom)
    }

    def "already handled tracking recognizes index subclasses"() {
        given:
        def database = new MySQLDatabase()
        def table = table()
        def handled = new CustomIndex("idxName1")
        handled.setRelation(table)
        handled.addColumn(new Column("firstname"))
        def lookup = new CustomIndex("idxName1")
        lookup.setRelation(table)
        lookup.addColumn(new Column("firstname"))
        def control = new DiffOutputControl()
        control.setAlreadyHandledMissing(handled)
        control.setAlreadyHandledUnexpected(handled)
        control.setAlreadyHandledChanged(handled)

        expect:
        control.alreadyHandledMissing(lookup, database)
        control.alreadyHandledUnexpected(lookup, database)
        control.alreadyHandledChanged(lookup, database)
    }

    def "already handled tracking uses database identifier matching for named indexes"() {
        given:
        def database = new H2Database()
        def table = table()
        def handled = index("IDX", table, "firstname")
        def lookup = index("\u0131dx", table, "firstname")
        def control = new DiffOutputControl()
        control.setAlreadyHandledMissing(handled)
        control.setAlreadyHandledUnexpected(handled)
        control.setAlreadyHandledChanged(handled)

        expect:
        control.alreadyHandledMissing(lookup, database)
        control.alreadyHandledUnexpected(lookup, database)
        control.alreadyHandledChanged(lookup, database)
    }

    private static Table table() {
        new Table("cat", "sch", "person")
    }

    private static Index index(String name, Table table, String... columns) {
        def index = new Index(name).setRelation(table)
        columns.each { index.addColumn(new Column(it)) }
        return index
    }

    private static Set<String> indexNames(DatabaseSnapshot snapshot) {
        snapshot.get(Index).collect { it.name } as Set
    }

    private static DatabaseSnapshot snapshotWith(Database database, List<Index> indexes) {
        def snapshot = new StandaloneIndexSnapshot(database, indexes)
        indexes.each { snapshot.includeIndex(it) }
        return snapshot
    }

    private static DatabaseSnapshot snapshotWithOrder(Database database, List<Index> indexes, List<Index> iterationOrder) {
        def snapshot = new OrderedIndexSnapshot(database, indexes, iterationOrder)
        indexes.each { snapshot.includeIndex(it) }
        return snapshot
    }

    private static DiffResult diff(DatabaseSnapshot reference, DatabaseSnapshot comparison) {
        def schemaComparison = new CompareControl.SchemaComparison(
                new CatalogAndSchema("cat", "sch"),
                new CatalogAndSchema("cat", "sch"))
        def compareControl = new CompareControl(
                [schemaComparison] as CompareControl.SchemaComparison[],
                [Index] as Set)
        return new StandardDiffGenerator().compare(reference, comparison, compareControl)
    }

    private static List<Change> generateChanges(DatabaseSnapshot reference, DatabaseSnapshot comparison) {
        def referenceSchema = reference.get(Table).iterator().next().getSchema().toCatalogAndSchema()
        def comparisonSchema = comparison.get(Table).iterator().next().getSchema().toCatalogAndSchema()
        def schemaComparison = new CompareControl.SchemaComparison(referenceSchema, comparisonSchema)
        def compareControl = new CompareControl(
                [schemaComparison] as CompareControl.SchemaComparison[],
                [Table, Column, Index, UniqueConstraint] as Set)
        def result = new StandardDiffGenerator().compare(reference, comparison, compareControl)
        def changeLog = new DiffToChangeLog(result, new DiffOutputControl())
        return changeLog.generateChangeSets().collectMany { it.changes }
    }

    private static DiffResult diffWithSnapshots(DatabaseSnapshot reference, DatabaseSnapshot comparison) {
        def referenceSchema = reference.get(Index).iterator().next().getSchema().toCatalogAndSchema()
        def comparisonSchema = comparison.get(Index).iterator().next().getSchema().toCatalogAndSchema()
        def schemaComparison = new CompareControl.SchemaComparison(referenceSchema, comparisonSchema)
        def compareControl = new CompareControl(
                [schemaComparison] as CompareControl.SchemaComparison[],
                [Index] as Set)
        return new StandardDiffGenerator().compare(reference, comparison, compareControl)
    }

    private H2DatabaseHandle h2(String... statements) {
        def databaseName = "index_test_" + UUID.randomUUID().toString().replace("-", "")
        def connection = DriverManager.getConnection("jdbc:h2:mem:${databaseName}", "sa", "")
        connections << connection
        connection.createStatement().withCloseable { statement ->
            statements.each { statement.execute(it) }
        }
        def database = DatabaseFactory.instance.findCorrectDatabaseImplementation(new JdbcConnection(connection))
        return new H2DatabaseHandle(connection, database)
    }

    private static DatabaseSnapshot snapshotH2(H2DatabaseHandle handle, Class<? extends DatabaseObject>... extraTypes) {
        def types = [Table, Column, Index] as Set<Class<? extends DatabaseObject>>
        types.addAll(extraTypes as List)
        def control = new SnapshotControl(handle.database, false, types as Class<? extends DatabaseObject>[])
        def table = new Table(handle.connection.catalog, "PUBLIC", "PERSON")
        return SnapshotGeneratorFactory.instance.createSnapshot(
                [table] as DatabaseObject[], handle.database, control)
    }

    private static DatabaseSnapshot snapshotSchemas(H2DatabaseHandle handle, String... schemas) {
        def namespaces = schemas.collect { new CatalogAndSchema(handle.connection.catalog, it) }
        return SnapshotGeneratorFactory.instance.createSnapshot(namespaces as CatalogAndSchema[], handle.database,
                new SnapshotControl(handle.database, Index))
    }

    private static class H2DatabaseHandle {
        final Connection connection
        final Database database

        H2DatabaseHandle(Connection connection, Database database) {
            this.connection = connection
            this.database = database
        }
    }

    private static class CustomIndex extends Index {
        CustomIndex(String name) {
            super(name)
        }
    }

    private static class StandaloneIndexSnapshot extends DatabaseSnapshot {

        private final List<Index> availableIndexes

        StandaloneIndexSnapshot(Database database, List<Index> availableIndexes)
                throws DatabaseException, InvalidExampleException {
            super(new DatabaseObject[0], database, new SnapshotControl(database, false, Index, CustomIndex))
            this.availableIndexes = availableIndexes
            snapshotControl.setSearchNestedObjects(false)
        }

        Index includeIndex(Index example) throws DatabaseException, InvalidExampleException {
            return include(example)
        }

        @Override
        protected SnapshotGeneratorChain createGeneratorChain(Class<? extends DatabaseObject> type, Database database) {
            def generators = new TreeSet<SnapshotGenerator>()
            generators.add(new AvailableIndexGenerator(database, availableIndexes))
            return new SnapshotGeneratorChain(generators)
        }
    }

    private static class OrderedIndexSnapshot extends StandaloneIndexSnapshot {

        private final List<Index> iterationOrder

        OrderedIndexSnapshot(Database database, List<Index> availableIndexes, List<Index> iterationOrder) {
            super(database, availableIndexes)
            this.iterationOrder = iterationOrder
        }

        @Override
        <T extends DatabaseObject> Set<T> get(Class<T> type) {
            if (type == Index.class) {
                return new LinkedHashSet<T>(iterationOrder as List<T>)
            }
            return super.get(type)
        }
    }

    private static class AvailableIndexGenerator implements SnapshotGenerator, Comparable<SnapshotGenerator> {

        private final Database database
        private final List<Index> availableIndexes

        AvailableIndexGenerator(Database database, List<Index> availableIndexes) {
            this.database = database
            this.availableIndexes = availableIndexes
        }

        @Override
        int getPriority(Class<? extends DatabaseObject> objectType, Database database) {
            return Index.isAssignableFrom(objectType) ? PRIORITY_DEFAULT : PRIORITY_NONE
        }

        @Override
        <T extends DatabaseObject> T snapshot(T example, DatabaseSnapshot snapshot, SnapshotGeneratorChain chain) {
            if (!(example instanceof Index)) {
                return null
            }
            Index wanted = (Index) example
            for (Index candidate : availableIndexes) {
                if (candidate.is(wanted)) {
                    return (T) candidate
                }
            }
            for (Index candidate : availableIndexes) {
                if (wanted.getName() != null) {
                    if (candidate.getName() == null
                            || !DefaultDatabaseObjectComparator.nameMatches(candidate, wanted, database)) {
                        continue
                    }
                }
                if (DatabaseObjectComparatorFactory.instance.isSameObject(candidate, wanted, null, database)) {
                    return (T) candidate
                }
            }
            return null
        }

        @Override
        Class<? extends DatabaseObject>[] addsTo() {
            return null
        }

        @Override
        Class<? extends SnapshotGenerator>[] replaces() {
            return null
        }

        @Override
        int compareTo(SnapshotGenerator other) {
            return 0
        }
    }
}
