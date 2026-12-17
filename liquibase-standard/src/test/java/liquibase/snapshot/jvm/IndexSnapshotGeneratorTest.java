package liquibase.snapshot.jvm;

import liquibase.database.core.MySQLDatabase;
import liquibase.structure.core.Column;
import liquibase.structure.core.Index;
import liquibase.structure.core.Table;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Two indexes with different names can cover the same columns; only the same named index
 * (read as clustered and non-clustered) may be collapsed when a table is snapshotted.
 */
public class IndexSnapshotGeneratorTest {

    private final MySQLDatabase database = new MySQLDatabase();
    private final Table table = new Table("catalog", "schema", "person");

    private Index index(String name) {
        return new Index(name).setRelation(table)
                .addColumn(new Column("firstname").setRelation(table));
    }

    @Test
    public void differentNamesOnSameColumnAreNotTheSameIndex() {
        assertFalse(IndexSnapshotGenerator.isSameIndex(database, index("idxName1"), index("idxName2")));
    }

    @Test
    public void sameNameIsTheSameIndexRegardlessOfCase() {
        assertTrue(IndexSnapshotGenerator.isSameIndex(database, index("idxName1"), index("IDXNAME1")));
    }

    @Test
    public void clusteredAndNonClusteredCopiesOfOneIndexShareAName() {
        Index clustered = index("idxName1");
        clustered.setClustered(true);
        assertTrue(IndexSnapshotGenerator.isSameIndex(database, clustered, index("idxName1")));
    }

    @Test
    public void unnamedIndexesKeepTheLegacyColumnBasedBehaviour() {
        assertTrue(IndexSnapshotGenerator.isSameIndex(database, index(null), index(null)));
    }
}
