package liquibase.diff.output.changelog.core;

import liquibase.change.Change;
import liquibase.change.core.AddUniqueConstraintChange;
import liquibase.change.core.DropUniqueConstraintChange;
import liquibase.database.Database;
import liquibase.database.core.OracleDatabase;
import liquibase.diff.ObjectDifferences;
import liquibase.diff.output.DiffOutputControl;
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

public class ChangedUniqueConstraintChangeGenerator extends AbstractIndexChangeGenerator implements ChangedObjectChangeGenerator {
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
        Schema comparisonSchema = comparisonUniqueConstraint == null ? null : comparisonUniqueConstraint.getSchema();
        if (comparisonUniqueConstraint == null) {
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

        Schema createSchema = getCreateSchema(uniqueConstraint.getSchema(), comparisonSchema, control,
                referenceDatabase, comparisonDatabase);
        Schema dropSchema = comparisonSchema == null ? createSchema : comparisonSchema;
        if (control.getIncludeCatalog() && dropSchema != null && createSchema != null) {
            dropUniqueConstraintChange.setCatalogName(dropSchema.getCatalogName());
            addUniqueConstraintChange.setCatalogName(createSchema.getCatalogName());
        }
        if (control.getIncludeSchema() && dropSchema != null && createSchema != null) {
            dropUniqueConstraintChange.setSchemaName(dropSchema.getName());
            addUniqueConstraintChange.setSchemaName(createSchema.getName());
        }

        Index backingIndex = uniqueConstraint.getBackingIndex();
        if (comparisonDatabase instanceof OracleDatabase) {
            if ((backingIndex != null) && (backingIndex.getName() != null)) {
                Index targetIndex = backingIndexForTarget(backingIndex, uniqueConstraint.getSchema(), createSchema,
                        control, referenceDatabase, comparisonDatabase);
                Change[] missingIndexChanges = ChangeGeneratorFactory.getInstance().fixMissing(targetIndex, control, referenceDatabase, comparisonDatabase);
                if (missingIndexChanges != null) {
                    returnList.addAll(Arrays.asList(missingIndexChanges));
                }

                addUniqueConstraintChange.setForIndexName(backingIndex.getName());
                Schema schema = targetIndex.getSchema();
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

        control.setAlreadyHandledChangedBackingIndex(backingIndex);

        returnList.add(addUniqueConstraintChange);

        return returnList.toArray(EMPTY_CHANGE);
    }

    protected DropUniqueConstraintChange createDropUniqueConstraintChange() {
        return new DropUniqueConstraintChange();
    }

    protected AddUniqueConstraintChange createAddUniqueConstraintChange() {
        return new AddUniqueConstraintChange();
    }
}
