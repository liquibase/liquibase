package liquibase.diff.output.changelog.core;

import liquibase.change.AddColumnConfig;
import liquibase.change.Change;
import liquibase.change.core.CreateIndexChange;
import liquibase.database.Database;
import liquibase.database.core.MSSQLDatabase;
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
        Schema schema = getCreateSchema(index.getSchema(), IndexTarget.getSchema(index), control,
                referenceDatabase, comparisonDatabase);
        if (control.includeTargetCatalog(schema, comparisonDatabase)) {
            change.setCatalogName(schema == null ? null : schema.getCatalogName());
        }
        if (control.includeTargetSchema(schema, comparisonDatabase)) {
            change.setSchemaName(schema == null ? null : schema.getName());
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

    protected CreateIndexChange createCreateIndexChange() {
        return new CreateIndexChange();
    }
}
