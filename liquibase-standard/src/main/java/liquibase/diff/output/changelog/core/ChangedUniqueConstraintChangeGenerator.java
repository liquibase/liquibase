package liquibase.diff.output.changelog.core;

import liquibase.change.Change;
import liquibase.change.core.AddUniqueConstraintChange;
import liquibase.change.core.DropUniqueConstraintChange;
import liquibase.database.Database;
import liquibase.database.core.OracleDatabase;
import liquibase.diff.ObjectDifferences;
import liquibase.diff.compare.CompareControl;
import liquibase.diff.output.DiffOutputControl;
import liquibase.diff.output.changelog.AbstractChangeGenerator;
import liquibase.diff.output.changelog.ChangeGeneratorChain;
import liquibase.diff.output.changelog.ChangeGeneratorFactory;
import liquibase.diff.output.changelog.ChangedObjectChangeGenerator;
import liquibase.structure.DatabaseObject;
import liquibase.structure.core.Index;
import liquibase.structure.core.Schema;
import liquibase.structure.core.UniqueConstraint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ChangedUniqueConstraintChangeGenerator extends AbstractChangeGenerator implements ChangedObjectChangeGenerator {
    @Override
    public int getPriority(Class<? extends DatabaseObject> objectType, Database database) {
        if (UniqueConstraint.class.isAssignableFrom(objectType)) {
            return PRIORITY_DEFAULT;
        }
        return PRIORITY_NONE;
    }

    @Override
    public Class<? extends DatabaseObject>[] runBeforeTypes() {
        return new Class[]{Index.class};
    }

    @Override
    public Class<? extends DatabaseObject>[] runAfterTypes() {
        return null;
    }

    @Override
    public Change[] fixChanged(DatabaseObject changedObject, ObjectDifferences differences, DiffOutputControl control, Database referenceDatabase, Database comparisonDatabase, ChangeGeneratorChain chain) {
        List<Change> returnList = new ArrayList<>();

        UniqueConstraint uniqueConstraint = (UniqueConstraint) changedObject;

        // Use the comparison object for the drop statement to get the correct constraint name from the target database
        UniqueConstraint comparisonUniqueConstraint = (UniqueConstraint) differences.getComparisonObject();
        boolean hasComparisonUniqueConstraint = comparisonUniqueConstraint != null;
        if (!hasComparisonUniqueConstraint) {
            comparisonUniqueConstraint = uniqueConstraint; // Fallback to reference object if comparison not available
        }

        DropUniqueConstraintChange dropUniqueConstraintChange = createDropUniqueConstraintChange();
        dropUniqueConstraintChange.setTableName(comparisonUniqueConstraint.getRelation().getName());
        dropUniqueConstraintChange.setConstraintName(comparisonUniqueConstraint.getName());

        AddUniqueConstraintChange addUniqueConstraintChange = createAddUniqueConstraintChange();
        addUniqueConstraintChange.setConstraintName(uniqueConstraint.getName());
        addUniqueConstraintChange.setTableName(uniqueConstraint.getRelation().getName());
        addUniqueConstraintChange.setColumnNames(uniqueConstraint.getColumnNames());

        returnList.add(dropUniqueConstraintChange);

        Schema comparisonSchema = comparisonUniqueConstraint.getSchema();
        Schema uniqueConstraintSchema = uniqueConstraint.getSchema();
        if (control.getIncludeCatalog() && comparisonSchema != null && uniqueConstraintSchema != null) {
            dropUniqueConstraintChange.setCatalogName(hasComparisonUniqueConstraint
                    ? comparisonSchema.getCatalogName()
                    : CompareControl.SchemaComparison.convertSchema(
                            comparisonSchema.getCatalogName(), control.getSchemaComparisons()));
            addUniqueConstraintChange.setCatalogName(uniqueConstraintSchema.getCatalogName());
        }
        if (control.getIncludeSchema() && comparisonSchema != null && uniqueConstraintSchema != null) {
            dropUniqueConstraintChange.setSchemaName(hasComparisonUniqueConstraint
                    ? comparisonSchema.getName()
                    : CompareControl.SchemaComparison.convertSchema(
                            comparisonSchema.getName(), control.getSchemaComparisons()));
            addUniqueConstraintChange.setSchemaName(uniqueConstraintSchema.getName());
        }

        Index backingIndex = uniqueConstraint.getBackingIndex();
        if (comparisonDatabase instanceof OracleDatabase) {
            if ((backingIndex != null) && (backingIndex.getName() != null)) {
                Change[] missingIndexChanges = ChangeGeneratorFactory.getInstance().fixMissing(backingIndex, control, referenceDatabase, comparisonDatabase);
                if (missingIndexChanges != null) {
                    returnList.addAll(Arrays.asList(missingIndexChanges));
                }

                addUniqueConstraintChange.setForIndexName(backingIndex.getName());
                Schema schema = backingIndex.getSchema();
                if (schema != null) {
                    if (control.getIncludeCatalog()) {
                        addUniqueConstraintChange.setForIndexCatalogName(schema.getCatalogName());
                    }
                    if (control.getIncludeSchema()) {
                        addUniqueConstraintChange.setForIndexSchemaName(schema.getName());
                    }
                }
            }
        }

        control.setAlreadyHandledChanged(backingIndex);

        returnList.add(addUniqueConstraintChange);

        return returnList.toArray(EMPTY_CHANGE);
    }

    @Override
    public Change[] fixSchema(Change[] changes, CompareControl.SchemaComparison[] schemaComparisons) {
        if (changes == null) {
            return null;
        }
        // Drop changes already target the comparison schema; only the add carries reference-side names.
        // Backing-index changes were already mapped by their own change generator chain.
        for (Change change : changes) {
            if (change instanceof AddUniqueConstraintChange) {
                super.fixSchema(new Change[]{ change }, schemaComparisons);
            }
        }
        return changes;
    }

    protected DropUniqueConstraintChange createDropUniqueConstraintChange() {
        return new DropUniqueConstraintChange();
    }

    protected AddUniqueConstraintChange createAddUniqueConstraintChange() {
        return new AddUniqueConstraintChange();
    }
}
