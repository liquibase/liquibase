package liquibase.diff.output.changelog.core;

import liquibase.change.AddColumnConfig;
import liquibase.change.Change;
import liquibase.change.core.CreateIndexChange;
import liquibase.database.AbstractJdbcDatabase;
import liquibase.database.Database;
import liquibase.database.core.MSSQLDatabase;
import liquibase.diff.DiffResult;
import liquibase.diff.IndexTarget;
import liquibase.diff.compare.DatabaseObjectComparatorFactory;
import liquibase.diff.output.DiffOutputControl;
import liquibase.diff.output.changelog.ChangeGeneratorChain;
import liquibase.diff.output.changelog.MissingObjectChangeGenerator;
import liquibase.structure.DatabaseObject;
import liquibase.structure.core.*;

public class MissingIndexChangeGenerator extends AbstractIndexChangeGenerator implements MissingObjectChangeGenerator {
    @Override
    public int getPriority(Class<? extends DatabaseObject> objectType, Database database) {
        if (Index.class.isAssignableFrom(objectType)) {
            return PRIORITY_DEFAULT;
        }
        return PRIORITY_NONE;
    }

    @Override
    public Class<? extends DatabaseObject>[] runAfterTypes() {
        return new Class[] {
                Table.class,
                Column.class
        };
    }

    @Override
    public Class<? extends DatabaseObject>[] runBeforeTypes() {
        return null;
    }

    @Override
    public Change[] fixMissing(DatabaseObject missingObject, DiffOutputControl control, Database referenceDatabase, Database comparisonDatabase, ChangeGeneratorChain chain) {
        Index index = (Index) missingObject;

        if (comparisonDatabase instanceof MSSQLDatabase && index.getRelation() instanceof Table) {
            PrimaryKey primaryKey = ((Table) index.getRelation()).getPrimaryKey();
            if ((primaryKey != null) && DatabaseObjectComparatorFactory.getInstance().isSameObject(missingObject,
                primaryKey.getBackingIndex(), control.getSchemaComparisons(), referenceDatabase)) {
                return EMPTY_CHANGE; //will be handled by the PK
            }
        }

        CreateIndexChange change = createCreateIndexChange();
        change.setTableName(index.getRelation().getName());
        if (control.getIncludeTablespace()) {
            change.setTablespace(index.getTablespace());
        }
        // A missing index may belong to a table that is also missing. MissingTableChangeGenerator
        // qualifies that table only from the explicit include flags, so do not add the non-default
        // target qualification here: the index must land wherever its table is created.
        boolean tableMissing = isTableMissing(index, referenceDatabase, comparisonDatabase);
        Schema schema = getCreateSchema(index.getSchema(), IndexTarget.getSchema(index), control,
                referenceDatabase, comparisonDatabase);
        boolean includeCatalog = tableMissing ? control.getIncludeCatalog()
                : control.includeIndexCatalog(schema, comparisonDatabase);
        boolean includeSchema = tableMissing ? control.getIncludeSchema()
                : control.includeIndexSchema(schema, comparisonDatabase);
        if (includeCatalog && schema != null) {
            change.setCatalogName(schema.getCatalogName());
        }
        if (includeSchema && schema != null) {
            change.setSchemaName(schema.getName());
        }
        change.setIndexName(index.getName());
        change.setUnique(((index.isUnique() != null) && index.isUnique()) ? Boolean.TRUE : null);
        change.setClustered(((index.getClustered() != null) && index.getClustered()) ? Boolean.TRUE : null);
        change.setUsing(index.getUsing());

        if (referenceDatabase.createsIndexesForForeignKeys()) {
            change.setAssociatedWith(index.getAssociatedWithAsString());
        }

        for (Column column : index.getColumns()) {
        	change.addColumn(new AddColumnConfig(column));
        }
        if (comparisonDatabase instanceof MSSQLDatabase) { 
        	for (String column : index.getIncludedColumns()) {
        		AddColumnConfig c = new AddColumnConfig(new Column(column));
        		c.setIncluded(true);
        		change.addColumn(c);
        	}
        }

        return new Change[] { change };
    }

    // DiffToChangeLog exposes the result on the comparison database for generators that need it,
    // as MissingUniqueConstraintChangeGenerator already does. Direct generator callers fall back
    // to the mapped destination.
    private static boolean isTableMissing(Index index, Database referenceDatabase, Database comparisonDatabase) {
        if (!(comparisonDatabase instanceof AbstractJdbcDatabase) || index.getRelation() == null
                || referenceDatabase == null) {
            return false;
        }
        Object diffResult = ((AbstractJdbcDatabase) comparisonDatabase).get("diffResult");
        if (!(diffResult instanceof DiffResult)) {
            return false;
        }
        DiffResult result = (DiffResult) diffResult;
        DatabaseObject relation = index.getRelation();
        if (IndexTarget.getSchema(index) != null) {
            // The index carries its selected target. Check that target exactly, without schema
            // mappings: another target may be equated with it through a shared reference mapping.
            for (DatabaseObject existing : result.getComparisonSnapshot().get(relation.getClass())) {
                if (DatabaseObjectComparatorFactory.getInstance()
                        .isSameObject(existing, relation, null, comparisonDatabase)) {
                    return false;
                }
            }
            return true;
        }
        // Same-side identity: schema mappings could otherwise make a missing table from another
        // mapping (A→B while looking for B) look like this index's table.
        for (DatabaseObject missing : result.getMissingObjects()) {
            if ((missing.getClass() == relation.getClass())
                    && DatabaseObjectComparatorFactory.getInstance()
                    .isSameObject(missing, relation, null, referenceDatabase)) {
                return true;
            }
        }
        return false;
    }

    protected CreateIndexChange createCreateIndexChange() {
        return new CreateIndexChange();
    }
}
