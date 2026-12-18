package liquibase.diff.output.changelog.core;

import liquibase.change.Change;
import liquibase.change.core.AddPrimaryKeyChange;
import liquibase.change.core.DropPrimaryKeyChange;
import liquibase.database.Database;
import liquibase.database.core.OracleDatabase;
import liquibase.diff.Difference;
import liquibase.diff.ObjectDifferences;
import liquibase.diff.output.DiffOutputControl;
import liquibase.diff.output.changelog.ChangeGeneratorChain;
import liquibase.diff.output.changelog.ChangeGeneratorFactory;
import liquibase.diff.output.changelog.ChangedObjectChangeGenerator;
import liquibase.structure.DatabaseObject;
import liquibase.structure.core.*;
import liquibase.util.StringUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static liquibase.structure.core.PrimaryKey.CLUSTERED_ATTRIBUTE;
import static liquibase.structure.core.PrimaryKey.VALIDATE_ATRIBUTE;

public class ChangedPrimaryKeyChangeGenerator extends AbstractIndexChangeGenerator implements ChangedObjectChangeGenerator {
    @Override
    public int getPriority(Class<? extends DatabaseObject> objectType, Database database) {
        if (PrimaryKey.class.isAssignableFrom(objectType)) {
            return PRIORITY_DEFAULT;
        }
        return PRIORITY_NONE;
    }

    @Override
    public Class<? extends DatabaseObject>[] runBeforeTypes() {
        return new Class[] {Index.class, UniqueConstraint.class };
    }

    @Override
    public Class<? extends DatabaseObject>[] runAfterTypes() {
        return null;
    }

    @Override
    public Change[] fixChanged(DatabaseObject changedObject, ObjectDifferences differences, DiffOutputControl control, Database referenceDatabase, Database comparisonDatabase, ChangeGeneratorChain chain) {

        removeInvalidDifferences(differences, referenceDatabase, comparisonDatabase);

        if (!differences.hasDifferences()) {
            return EMPTY_CHANGE;
        }

        PrimaryKey pk = (PrimaryKey) changedObject;

        // Use the comparison object for the drop statement to get the correct constraint name from the target database
        PrimaryKey comparisonPk = (PrimaryKey) differences.getComparisonObject();
        Schema comparisonSchema = comparisonPk == null ? null : comparisonPk.getSchema();
        if (comparisonPk == null) {
            comparisonPk = pk; // Fallback to reference object if comparison not available
        }

        List<Change> returnList = new ArrayList<>();


        DropPrimaryKeyChange dropPkChange = new DropPrimaryKeyChange();
        dropPkChange.setTableName(comparisonPk.getTable().getName());
        dropPkChange.setConstraintName(comparisonPk.getName());
        returnList.add(dropPkChange);

        AddPrimaryKeyChange addPkChange = new AddPrimaryKeyChange();
        addPkChange.setTableName(pk.getTable().getName());
        addPkChange.setColumnNames(pk.getColumnNames());
        addPkChange.setConstraintName(pk.getName());

        Schema createSchema = getCreateSchema(pk.getSchema(), comparisonSchema, control, referenceDatabase, comparisonDatabase);
        Index backingIndex = pk.getBackingIndex();
        if (comparisonDatabase instanceof OracleDatabase) {
            if ((backingIndex != null) && (backingIndex.getName() != null)) {
                Index targetIndex = backingIndexForTarget(backingIndex, pk.getSchema(), createSchema,
                        control, referenceDatabase, comparisonDatabase);
                Change[] indexChanges = ChangeGeneratorFactory.getInstance().fixMissing(targetIndex, control, referenceDatabase, comparisonDatabase);
                if (indexChanges != null) {
                    returnList.addAll(Arrays.asList(indexChanges));
                }

                addPkChange.setForIndexName(backingIndex.getName());
                Schema schema = targetIndex.getSchema();
                if (schema != null) {
                    if (control.getIncludeCatalog()) {
                        addPkChange.setForIndexCatalogName(schema.getCatalogName());
                    }
                    if (control.getIncludeSchema()) {
                        addPkChange.setForIndexSchemaName(schema.getName());
                    }
                }
            }
        }
        returnList.add(addPkChange);

        Schema dropSchema = comparisonSchema == null ? createSchema : comparisonSchema;
        if (control.getIncludeCatalog() && dropSchema != null && createSchema != null) {
            dropPkChange.setCatalogName(dropSchema.getCatalogName());
            addPkChange.setCatalogName(createSchema.getCatalogName());
        }
        if (control.getIncludeSchema() && dropSchema != null && createSchema != null) {
            dropPkChange.setSchemaName(dropSchema.getName());
            addPkChange.setSchemaName(createSchema.getName());
        }

        Difference columnDifferences = differences.getDifference("columns");
        List<Column> referenceColumns;
        List<Column> comparedColumns;
        if (columnDifferences == null) {
            referenceColumns = pk.getColumns();
            comparedColumns = pk.getColumns();
        } else {
            referenceColumns = (List<Column>) columnDifferences.getReferenceValue();
            comparedColumns = (List<Column>) columnDifferences.getComparedValue();
        }

        StringUtil.ToStringFormatter formatter = new StringUtil.ToStringFormatter();

        control.setAlreadyHandledChangedBackingIndex(backingIndex);

        control.setAlreadyHandledChanged(new UniqueConstraint().setRelation(pk.getTable()).setColumns(referenceColumns));
        if (!StringUtil.join(referenceColumns, ",", formatter).equalsIgnoreCase(StringUtil.join(comparedColumns, "," , formatter))) {
            control.setAlreadyHandledChanged(new UniqueConstraint().setRelation(pk.getTable()).setColumns(comparedColumns));
        }

        return returnList.toArray(EMPTY_CHANGE);
    }

    private void removeInvalidDifferences(ObjectDifferences differences, Database referenceDatabase, Database comparisonDatabase) {
        //don't try to recreate PKs that differ in just clustered
        Difference clusteredDiff = differences.getDifference(CLUSTERED_ATTRIBUTE);
        if (clusteredDiff != null && ((clusteredDiff.getReferenceValue() == null) || (clusteredDiff.getComparedValue() == null))) {
            differences.removeDifference(CLUSTERED_ATTRIBUTE);
        }

        // as only oracle supports PK validate, we will use it only for Oracle vs Oracle comparisons
        if (differences.getDifference(VALIDATE_ATRIBUTE) != null &&
            (!(comparisonDatabase instanceof OracleDatabase) || (!(referenceDatabase instanceof OracleDatabase)))) {
            differences.removeDifference(VALIDATE_ATRIBUTE);
        }
    }
}
