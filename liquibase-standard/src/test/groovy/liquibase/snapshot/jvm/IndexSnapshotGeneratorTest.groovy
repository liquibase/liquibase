package liquibase.snapshot.jvm

import liquibase.database.core.MySQLDatabase
import liquibase.structure.core.Column
import liquibase.structure.core.Index
import liquibase.structure.core.Table
import spock.lang.Specification

/**
 * Two indexes with different names can cover the same columns; only the same named index
 * (read as clustered and non-clustered) may be collapsed when a table is snapshotted.
 */
class IndexSnapshotGeneratorTest extends Specification {

    private final MySQLDatabase database = new MySQLDatabase()
    private final Table table = new Table("catalog", "schema", "person")

    private Index index(String name) {
        return new Index(name)
                .setRelation(table)
                .addColumn(new Column("firstname").setRelation(table))
    }

    def "different names on same column are not the same index"() {
        expect:
        !IndexSnapshotGenerator.isSameIndex(database, index("idxName1"), index("idxName2"))
    }

    def "same name is the same index regardless of case when identifiers are case-insensitive"() {
        expect:
        IndexSnapshotGenerator.isSameIndex(database, index("idxName1"), index("IDXNAME1"))
    }

    def "differently cased names are different indexes when identifiers are case-sensitive"() {
        given:
        database.setCaseSensitive(true)

        expect:
        !IndexSnapshotGenerator.isSameIndex(database, index("idxName1"), index("IDXNAME1"))
        IndexSnapshotGenerator.isSameIndex(database, index("idxName1"), index("idxName1"))
    }

    def "clustered and non-clustered copies of one index share a name"() {
        given:
        def clustered = index("idxName1")
        clustered.setClustered(true)

        expect:
        IndexSnapshotGenerator.isSameIndex(database, clustered, index("idxName1"))
    }

    def "unnamed indexes keep the legacy column-based behaviour"() {
        expect:
        IndexSnapshotGenerator.isSameIndex(database, index(null), index(null))
    }
}
