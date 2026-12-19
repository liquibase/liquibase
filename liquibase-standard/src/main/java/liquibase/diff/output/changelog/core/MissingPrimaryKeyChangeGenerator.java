package liquibase.diff.output.changelog.core;

import liquibase.CatalogAndSchema;
import liquibase.change.Change;
import liquibase.change.core.AddPrimaryKeyChange;
import liquibase.database.Database;
import liquibase.database.core.*;
import liquibase.diff.IndexTarget;
import liquibase.diff.compare.CompareControl;
import liquibase.diff.output.DiffOutputControl;
import liquibase.diff.output.changelog.AbstractChangeGenerator;
import liquibase.diff.output.changelog.ChangeGeneratorChain;
import liquibase.diff.output.changelog.ChangeGeneratorFactory;
import liquibase.diff.output.changelog.MissingObjectChangeGenerator;
import liquibase.exception.UnexpectedLiquibaseException;
import liquibase.snapshot.SnapshotGeneratorFactory;
import liquibase.structure.DatabaseObject;
import liquibase.structure.core.*;

import java.util.ArrayList;
import java.util.List;

public class MissingPrimaryKeyChangeGenerator extends AbstractChangeGenerator implements MissingObjectChangeGenerator {

    @Override
    public int getPriority(Class<? extends DatabaseObject> objectType, Database database) {
        if (PrimaryKey.class.isAssignableFrom(objectType)) {
            return PRIORITY_DEFAULT;
        }
        return PRIORITY_NONE;

    }

    @Override
    public Class<? extends DatabaseObject>[] runAfterTypes() {
        return new Class[]{
                Table.class,
                Column.class
        };

    }

    @Override
    public Class<? extends DatabaseObject>[] runBeforeTypes() {
        return new Class[]{
                Index.class
        };
    }

    @Override
    public Change[] fixMissing(DatabaseObject missingObject, DiffOutputControl control, Database referenceDatabase, Database comparisonDatabase, ChangeGeneratorChain chain) {
        List<Change> returnList = new ArrayList<>();

        PrimaryKey pk = (PrimaryKey) missingObject;

        AddPrimaryKeyChange change = createAddPrimaryKeyChange();
        change.setTableName(pk.getTable().getName());
        Schema tableSchema = control.resolveSchema(pk.getTable().getSchema(), null,
                referenceDatabase, comparisonDatabase);
        if (tableSchema != null && control.includeTargetCatalog(tableSchema, comparisonDatabase)) {
            change.setCatalogName(tableSchema.getCatalogName());
        }
        if (tableSchema != null && control.includeTargetSchema(tableSchema, comparisonDatabase)) {
            change.setSchemaName(tableSchema.getName());
        }
        change.setConstraintName(pk.getName());
        change.setColumnNames(pk.getColumnNames());
        if (control.getIncludeTablespace()) {
            change.setTablespace(pk.getTablespace());
        }

        if ((referenceDatabase instanceof MSSQLDatabase) && (pk.getBackingIndex() != null) && (pk.getBackingIndex()
            .getClustered() != null) && !pk.getBackingIndex().getClustered()) {
            change.setClustered(false);
        }
        if ((referenceDatabase instanceof PostgresDatabase) && (pk.getBackingIndex() != null) && (pk.getBackingIndex
            ().getClustered() != null) && pk.getBackingIndex().getClustered()) {
            change.setClustered(true);
        }

        if ((comparisonDatabase instanceof OracleDatabase) || ((comparisonDatabase instanceof AbstractDb2Database) && (pk
            .getBackingIndex() != null) && !comparisonDatabase.isSystemObject(pk.getBackingIndex()))) {
            Index backingIndex = pk.getBackingIndex();
            if ((backingIndex != null) && (backingIndex.getName() != null)) {
                // Keep the original snapshot object untouched and give the delegated index its own
                // destination key, so it is not resolved through the mapping a second time. Probe
                // the namespace the output actually addresses: with both inclusion options
                // explicitly disabled, an unqualified change lands in the deployment default.
                Index targetIndex = tableSchema == null ? backingIndex : IndexTarget.inSchema(backingIndex, tableSchema);
                Schema probeSchema = tableSchema;
                if (probeSchema != null && !control.includeTargetCatalog(probeSchema, comparisonDatabase)
                        && !control.includeTargetSchema(probeSchema, comparisonDatabase)) {
                    CatalogAndSchema deploymentDefault = comparisonDatabase.getDefaultSchema();
                    probeSchema = new Schema(deploymentDefault.getCatalogName(), deploymentDefault.getSchemaName());
                }
                Index probeIndex = probeSchema == null ? backingIndex : IndexTarget.inSchema(backingIndex, probeSchema);
                try {
                    if (referenceDatabase.equals(comparisonDatabase) || !SnapshotGeneratorFactory.getInstance().has(probeIndex, comparisonDatabase)) {
                        Change[] fixes = ChangeGeneratorFactory.getInstance().fixMissing(probeIndex, control, referenceDatabase, comparisonDatabase);

                        if (fixes != null) {
                            for (Change fix : fixes) {
                                if (fix != null) {
                                    returnList.add(fix);
                                }
                            }
                        }
                    }
                } catch (Exception e) {
                    throw new UnexpectedLiquibaseException(e);
                }

                change.setForIndexName(backingIndex.getName());
                if (tableSchema != null && control.includeTargetCatalog(tableSchema, comparisonDatabase)) {
                    change.setForIndexCatalogName(tableSchema.getCatalogName());
                }
                if (tableSchema != null && control.includeTargetSchema(tableSchema, comparisonDatabase)) {
                    change.setForIndexSchemaName(tableSchema.getName());
                }
            }
        }

        // Mark the key the diff actually emits: the target copy when targets are keyed,
        // otherwise the raw reference index. A reference-keyed marker under target keys would
        // also hide an independent missing index on the reference schema.
        Index handledBackingIndex = pk.getBackingIndex();
        if (handledBackingIndex != null && tableSchema != null
                && IndexTarget.usesTargetKeys(control.getSchemaComparisons(), referenceDatabase, comparisonDatabase)) {
            handledBackingIndex = IndexTarget.inSchema(handledBackingIndex, tableSchema);
        }
        control.setAlreadyHandledMissing(handledBackingIndex);
        returnList.add(change);

        return returnList.toArray(EMPTY_CHANGE);

    }

    @Override
    public Change[] fixSchema(Change[] changes, CompareControl.SchemaComparison[] schemaComparisons) {
        // The destination is resolved from the mapping in fixMissing.
        return changes;
    }

    protected AddPrimaryKeyChange createAddPrimaryKeyChange() {
        return new AddPrimaryKeyChange();
    }

}
