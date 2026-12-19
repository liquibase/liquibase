package liquibase.diff.output.changelog.core;

import liquibase.change.AddColumnConfig;
import liquibase.change.Change;
import liquibase.change.core.CreateIndexChange;
import liquibase.database.AbstractJdbcDatabase;
import liquibase.database.Database;
import liquibase.database.core.MSSQLDatabase;
import liquibase.diff.DiffResult;
import liquibase.diff.IndexTarget;
import liquibase.diff.compare.CompareControl;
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
        // A missing index may belong to a table that is also missing. Its create follows the
        // explicit include flags and the same schema conversion as MissingTableChangeGenerator,
        // so the index lands wherever its table is created.
        boolean tableMissing = isTableMissing(index, referenceDatabase, comparisonDatabase);
        Schema schema = getCreateSchema(index.getSchema(), IndexTarget.getSchema(index), control,
                referenceDatabase, comparisonDatabase);
        if (tableMissing) {
            if (control.getIncludeCatalog() && index.getSchema() != null) {
                change.setCatalogName(tableDestination(index.getSchema().getCatalogName(), control));
            }
            if (control.getIncludeSchema() && index.getSchema() != null) {
                change.setSchemaName(tableDestination(index.getSchema().getName(), control));
            }
        } else {
            if (control.includeIndexCatalog(schema, comparisonDatabase)) {
                change.setCatalogName(schema == null ? null : schema.getCatalogName());
            }
            if (control.includeIndexSchema(schema, comparisonDatabase)) {
                change.setSchemaName(schema == null ? null : schema.getName());
            }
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
            // StandardDiffGenerator already turns a target-keyed index into the reference index
            // when its table is being created. A wrapped index keeps its selected target: either
            // the table exists there, or an index-only comparison cannot know it is missing.
            return false;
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

    // Mirrors the conversion AbstractChangeGenerator.fixSchema applies to the table change.
    private static String tableDestination(String value, DiffOutputControl control) {
        String converted = CompareControl.SchemaComparison.convertSchema(value, control.getSchemaComparisons());
        return converted == null ? value : converted;
    }

    protected CreateIndexChange createCreateIndexChange() {
        return new CreateIndexChange();
    }
}
