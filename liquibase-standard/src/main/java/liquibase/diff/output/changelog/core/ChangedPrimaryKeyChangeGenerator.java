package liquibase.diff.output.changelog.core;

import liquibase.change.Change;
import liquibase.change.core.AddPrimaryKeyChange;
import liquibase.change.core.DropPrimaryKeyChange;
import liquibase.database.Database;
import liquibase.database.core.OracleDatabase;
import liquibase.diff.Difference;
import liquibase.diff.ObjectDifferences;
import liquibase.diff.compare.CompareControl;
import liquibase.diff.output.DiffOutputControl;
import liquibase.diff.output.changelog.AbstractChangeGenerator;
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

public class ChangedPrimaryKeyChangeGenerator extends AbstractChangeGenerator implements ChangedObjectChangeGenerator {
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
        boolean hasComparisonPk = comparisonPk != null;
        if (!hasComparisonPk) {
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

        if (comparisonDatabase instanceof OracleDatabase) {
            Index backingIndex = pk.getBackingIndex();
            if ((backingIndex != null) && (backingIndex.getName() != null)) {
                Change[] indexChanges = ChangeGeneratorFactory.getInstance().fixMissing(backingIndex, control, referenceDatabase, comparisonDatabase);
                if (indexChanges != null) {
                    returnList.addAll(Arrays.asList(indexChanges));
                }

                addPkChange.setForIndexName(backingIndex.getName());
                Schema schema = backingIndex.getSchema();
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

        Schema comparisonSchema = comparisonPk.getSchema();
        Schema pkSchema = pk.getSchema();
        if (control.getIncludeCatalog() && comparisonSchema != null && pkSchema != null) {
            dropPkChange.setCatalogName(hasComparisonPk
                    ? comparisonSchema.getCatalogName()
                    : CompareControl.SchemaComparison.convertSchema(
                            comparisonSchema.getCatalogName(), control.getSchemaComparisons()));
            addPkChange.setCatalogName(pkSchema.getCatalogName());
        }
        if (control.getIncludeSchema() && comparisonSchema != null && pkSchema != null) {
            dropPkChange.setSchemaName(hasComparisonPk
                    ? comparisonSchema.getName()
                    : CompareControl.SchemaComparison.convertSchema(
                            comparisonSchema.getName(), control.getSchemaComparisons()));
            addPkChange.setSchemaName(pkSchema.getName());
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

        control.setAlreadyHandledChanged(new Index().setRelation(pk.getTable()).setColumns(referenceColumns));
        if (!StringUtil.join(referenceColumns, ",", formatter).equalsIgnoreCase(StringUtil.join(comparedColumns, ",", formatter))) {
            control.setAlreadyHandledChanged(new Index().setRelation(pk.getTable()).setColumns(comparedColumns));
        }

        control.setAlreadyHandledChanged(new UniqueConstraint().setRelation(pk.getTable()).setColumns(referenceColumns));
        if (!StringUtil.join(referenceColumns, ",", formatter).equalsIgnoreCase(StringUtil.join(comparedColumns, "," , formatter))) {
            control.setAlreadyHandledChanged(new UniqueConstraint().setRelation(pk.getTable()).setColumns(comparedColumns));
        }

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
            if (change instanceof AddPrimaryKeyChange) {
                super.fixSchema(new Change[]{ change }, schemaComparisons);
            }
        }
        return changes;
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
