package liquibase.diff.output.changelog.core;

import liquibase.change.AddColumnConfig;
import liquibase.change.Change;
import liquibase.change.core.AddPrimaryKeyChange;
import liquibase.change.core.AddUniqueConstraintChange;
import liquibase.change.core.CreateIndexChange;
import liquibase.change.core.DropIndexChange;
import liquibase.change.core.DropPrimaryKeyChange;
import liquibase.change.core.DropUniqueConstraintChange;
import liquibase.database.Database;
import liquibase.diff.Difference;
import liquibase.diff.ObjectDifferences;
import liquibase.diff.compare.CompareControl;
import liquibase.diff.compare.DatabaseObjectComparatorFactory;
import liquibase.diff.compare.core.DefaultDatabaseObjectComparator;
import liquibase.diff.output.DiffOutputControl;
import liquibase.diff.output.changelog.AbstractChangeGenerator;
import liquibase.diff.output.changelog.ChangeGeneratorChain;
import liquibase.diff.output.changelog.ChangeGeneratorFactory;
import liquibase.diff.output.changelog.ChangedObjectChangeGenerator;
import liquibase.structure.DatabaseObject;
import liquibase.structure.core.*;
import liquibase.util.StringUtil;

import java.util.ArrayList;
import java.util.List;

public class ChangedIndexChangeGenerator extends AbstractChangeGenerator implements ChangedObjectChangeGenerator {
    @Override
    public int getPriority(Class<? extends DatabaseObject> objectType, Database database) {
        if (Index.class.isAssignableFrom(objectType)) {
            return PRIORITY_DEFAULT;
        }
        return PRIORITY_NONE;
    }

    @Override
    public Class<? extends DatabaseObject>[] runBeforeTypes() {
        return null;
    }

    @Override
    public Class<? extends DatabaseObject>[] runAfterTypes() {
        return null;
    }

    @Override
    public Change[] fixChanged(DatabaseObject changedObject, ObjectDifferences differences, DiffOutputControl control, Database referenceDatabase, Database comparisonDatabase, ChangeGeneratorChain chain) {
        //don't try to recreate indexes that differ in just clustered
        Difference clusteredDiff = differences.getDifference("clustered");
        if (clusteredDiff != null) {
            if ((clusteredDiff.getReferenceValue() == null) || (clusteredDiff.getComparedValue() == null)) {
                differences.removeDifference("clustered");
            }
        }

        for (String field : getIgnoredFields()) {
            differences.removeDifference(field);
        }

        if (!differences.hasDifferences()) {
            return EMPTY_CHANGE;
        }

        Index index = (Index) changedObject;

        if (index.getRelation() != null && index.getRelation() instanceof Table) {
            Table referenceTable = (Table) index.getRelation();
            // The comparison object is the matching Index on the comparison (target) database. Resolve the target
            // constraint from its table so the delegated PK/UC generator builds the drop statement with the target
            // constraint name (#7500) instead of falling back to the reference name and reintroducing #7461 (#7846).
            Index comparisonIndex = (differences.getComparisonObject() instanceof Index) ? (Index) differences.getComparisonObject() : null;
            Table comparisonTable = ((comparisonIndex != null) && (comparisonIndex.getRelation() instanceof Table)) ? (Table) comparisonIndex.getRelation() : null;

            PrimaryKey referencePrimaryKey = referenceTable.getPrimaryKey();
            if ((referencePrimaryKey != null)
                && isBackingIndex(referencePrimaryKey.getBackingIndex(), changedObject,
                    differences.getSchemaComparisons(), comparisonDatabase)) {
                PrimaryKey comparisonPrimaryKey = (comparisonTable != null) ? comparisonTable.getPrimaryKey() : null;
                return ChangeGeneratorFactory.getInstance().fixChanged(referencePrimaryKey, asConstraintDifferences(differences, referencePrimaryKey, comparisonPrimaryKey), control, referenceDatabase, comparisonDatabase);
            }

            List<UniqueConstraint> uniqueConstraints = referenceTable.getUniqueConstraints();
            if (uniqueConstraints != null) {
                for (UniqueConstraint constraint : uniqueConstraints) {
                    if (isBackingIndex(constraint.getBackingIndex(), changedObject,
                            differences.getSchemaComparisons(), comparisonDatabase)) {
                        UniqueConstraint comparisonUniqueConstraint = findComparisonUniqueConstraint(comparisonTable, comparisonIndex, differences, comparisonDatabase);
                        return ChangeGeneratorFactory.getInstance().fixChanged(constraint, asConstraintDifferences(differences, constraint, comparisonUniqueConstraint), control, referenceDatabase, comparisonDatabase);
                    }
                }
            }
        }

        // Use the comparison object for the drop statement to get the correct index name from the target database
        Index comparisonIndex = (Index) differences.getComparisonObject();
        boolean hasComparisonIndex = comparisonIndex != null;
        if (!hasComparisonIndex) {
            comparisonIndex = index; // Fallback to reference object if comparison not available
        }

        DropIndexChange dropIndexChange = createDropIndexChange();
        dropIndexChange.setTableName(comparisonIndex.getRelation().getName());
        dropIndexChange.setIndexName(comparisonIndex.getName());

        CreateIndexChange addIndexChange = createCreateIndexChange();
        addIndexChange.setTableName(index.getRelation().getName());
        List<AddColumnConfig> columns = new ArrayList<>();
        for (Column col : index.getColumns()) {
            columns.add(new AddColumnConfig(col));
        }
        addIndexChange.setColumns(columns);
        addIndexChange.setIndexName(index.getName());
        addIndexChange.setUnique(index.isUnique());
        addIndexChange.setUsing(index.getUsing());

        Schema comparisonSchema = comparisonIndex.getSchema();
        Schema indexSchema = index.getSchema();
        if (control.getIncludeCatalog() && comparisonSchema != null && indexSchema != null) {
            dropIndexChange.setCatalogName(hasComparisonIndex
                    ? comparisonSchema.getCatalogName()
                    : CompareControl.SchemaComparison.convertSchema(
                            comparisonSchema.getCatalogName(), control.getSchemaComparisons()));
            addIndexChange.setCatalogName(indexSchema.getCatalogName());
        }
        if (control.getIncludeSchema() && comparisonSchema != null && indexSchema != null) {
            dropIndexChange.setSchemaName(hasComparisonIndex
                    ? comparisonSchema.getName()
                    : CompareControl.SchemaComparison.convertSchema(
                            comparisonSchema.getName(), control.getSchemaComparisons()));
            addIndexChange.setSchemaName(indexSchema.getName());
        }

        Difference columnsDifference = differences.getDifference("columns");

        if (columnsDifference != null) {
            List<Column> referenceColumns = (List<Column>) columnsDifference.getReferenceValue();
            List<Column> comparedColumns = (List<Column>) columnsDifference.getComparedValue();

            StringUtil.StringUtilFormatter<Column> formatter = obj -> obj.toString(false);

            // The emitted drop/create changes address this index only. Scope the acknowledgment
            // to the changed object instead of an unnamed column-based marker, which would
            // suppress another independently named index covering the same columns. An unnamed
            // index has no name to scope by, so leave its changes unacknowledged rather than
            // falling back to the legacy unnamed-marker matching.
            if (index.getName() != null) {
                control.setAlreadyHandledChanged(index);
            }

            if ((index.isUnique() != null) && index.isUnique()) {
                control.setAlreadyHandledChanged(new UniqueConstraint().setRelation(index.getRelation()).setColumns(referenceColumns));
                if (!StringUtil.join(referenceColumns, ",", formatter).equalsIgnoreCase(StringUtil.join(comparedColumns, ",", formatter))) {
                    control.setAlreadyHandledChanged(new UniqueConstraint().setRelation(index.getRelation()).setColumns(comparedColumns));
                }
            }
        }

        return new Change[] { dropIndexChange, addIndexChange };
    }

    protected String[] getIgnoredFields() {
        return new String[] {
                "padIndex",
                "fillFactor",
                "ignoreDuplicateKeys",
                "recomputeStatistics",
                "incrementalStatistics",
                "allowRowLocks",
                "allowPageLocks",
                "dataCompression",
                "includedColumns"
        };
    }

    @Override
    public Change[] fixSchema(Change[] changes, CompareControl.SchemaComparison[] schemaComparisons) {
        if (changes == null) {
            return null;
        }
        // Delegated primary-key/unique-constraint changes were already mapped by the delegated
        // generator chain; only the directly generated index changes need mapping here.
        for (Change change : changes) {
            if (change instanceof DropPrimaryKeyChange || change instanceof AddPrimaryKeyChange
                    || change instanceof DropUniqueConstraintChange || change instanceof AddUniqueConstraintChange) {
                return changes;
            }
        }
        // The drop already targets the comparison schema; only the create carries reference-side
        // schema names that should be mapped to the comparison schema. If a comparison snapshot
        // index was matched via a reference-schema fallback, map its reference-only schema to the
        // mapped comparison schema so the drop does not target an unrelated schema.
        for (Change change : changes) {
            if (change instanceof DropIndexChange) {
                DropIndexChange dropIndexChange = (DropIndexChange) change;
                dropIndexChange.setSchemaName(mapReferenceSchemaToComparisonSchema(
                        dropIndexChange.getSchemaName(), schemaComparisons, false));
                dropIndexChange.setCatalogName(mapReferenceSchemaToComparisonSchema(
                        dropIndexChange.getCatalogName(), schemaComparisons, true));
            } else {
                super.fixSchema(new Change[]{ change }, schemaComparisons);
            }
        }
        return changes;
    }

    private static String mapReferenceSchemaToComparisonSchema(String value,
            CompareControl.SchemaComparison[] schemaComparisons, boolean catalog) {
        if ((value == null) || (schemaComparisons == null) || (schemaComparisons.length == 0)) {
            return value;
        }
        String converted = null;
        for (CompareControl.SchemaComparison comparison : schemaComparisons) {
            String referenceValue = catalog
                    ? comparison.getReferenceSchema().getCatalogName()
                    : comparison.getReferenceSchema().getSchemaName();
            String comparisonValue = catalog
                    ? comparison.getComparisonSchema().getCatalogName()
                    : comparison.getComparisonSchema().getSchemaName();
            if (value.equalsIgnoreCase(comparisonValue)) {
                return value;
            }
            if (value.equalsIgnoreCase(referenceValue) && (comparisonValue != null)) {
                converted = comparisonValue;
            }
        }
        return (converted != null) ? converted : value;
    }

    protected DropIndexChange createDropIndexChange() {
        return new DropIndexChange();
    }

    protected CreateIndexChange createCreateIndexChange() {
        return new CreateIndexChange();
    }

    // IndexComparator treats same-column indexes with different names as equivalent. Delegation to a
    // PK/unique-constraint generator must only happen for the constraint's actual backing index, not
    // for a separate named index that happens to cover the same columns.
    private boolean isBackingIndex(Index backingIndex, DatabaseObject changedObject,
                                   CompareControl.SchemaComparison[] schemaComparisons, Database comparisonDatabase) {
        if ((backingIndex == null) || !(changedObject instanceof Index)) {
            return false;
        }
        Index changedIndex = (Index) changedObject;
        if ((backingIndex.getName() == null) != (changedIndex.getName() == null)) {
            return false;
        }
        if ((backingIndex.getName() != null)
                && !DefaultDatabaseObjectComparator.nameMatches(backingIndex, changedIndex, comparisonDatabase)) {
            return false;
        }
        return DatabaseObjectComparatorFactory.getInstance()
                .isSameObject(backingIndex, changedIndex, schemaComparisons, comparisonDatabase);
    }

    // Rebuilds the index differences for the backing PK/UC: the comparison object becomes the matching target
    // constraint (so the drop uses the target name, #7500), while the index field differences are carried over so the
    // constraint generator's hasDifferences()/getDifference() behavior is unchanged (#7846).
    private ObjectDifferences asConstraintDifferences(ObjectDifferences indexDifferences, DatabaseObject referenceConstraint, DatabaseObject comparisonConstraint) {
        ObjectDifferences constraintDifferences = new ObjectDifferences(indexDifferences.getCompareControl(), referenceConstraint, comparisonConstraint);
        for (Difference difference : indexDifferences.getDifferences()) {
            constraintDifferences.addDifference(difference.getMessage(), difference.getField(), difference.getReferenceValue(), difference.getComparedValue());
        }
        return constraintDifferences;
    }

    // Finds the unique constraint on the comparison (target) table backed by the comparison index, mirroring the
    // reference-side lookup that triggers delegation. Returns null when the target side is unavailable.
    private UniqueConstraint findComparisonUniqueConstraint(Table comparisonTable, Index comparisonIndex, ObjectDifferences differences, Database comparisonDatabase) {
        if (comparisonTable == null) {
            return null;
        }
        List<UniqueConstraint> comparisonConstraints = comparisonTable.getUniqueConstraints();
        if (comparisonConstraints == null) {
            return null;
        }
        for (UniqueConstraint comparisonConstraint : comparisonConstraints) {
            if (isBackingIndex(comparisonConstraint.getBackingIndex(), comparisonIndex,
                    differences.getSchemaComparisons(), comparisonDatabase)) {
                return comparisonConstraint;
            }
        }
        return null;
    }
}
