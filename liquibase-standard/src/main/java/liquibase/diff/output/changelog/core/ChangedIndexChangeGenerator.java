package liquibase.diff.output.changelog.core;

import liquibase.change.AddColumnConfig;
import liquibase.change.Change;
import liquibase.change.core.CreateIndexChange;
import liquibase.change.core.DropIndexChange;
import liquibase.database.Database;
import liquibase.diff.Difference;
import liquibase.diff.ObjectDifferences;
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
                && isBackingIndex(referencePrimaryKey.getBackingIndex(), index, differences, comparisonDatabase, referencePrimaryKey)) {
                PrimaryKey comparisonPrimaryKey = (comparisonTable != null) ? comparisonTable.getPrimaryKey() : null;
                return ChangeGeneratorFactory.getInstance().fixChanged(referencePrimaryKey, asConstraintDifferences(differences, referencePrimaryKey, comparisonPrimaryKey), control, referenceDatabase, comparisonDatabase);
            }

            List<UniqueConstraint> uniqueConstraints = referenceTable.getUniqueConstraints();
            if (uniqueConstraints != null) {
                for (UniqueConstraint constraint : uniqueConstraints) {
                    if (isBackingIndex(constraint.getBackingIndex(), index, differences, comparisonDatabase, constraint)) {
                        UniqueConstraint comparisonUniqueConstraint = findComparisonUniqueConstraint(comparisonTable, comparisonIndex, differences, comparisonDatabase);
                        return ChangeGeneratorFactory.getInstance().fixChanged(constraint, asConstraintDifferences(differences, constraint, comparisonUniqueConstraint), control, referenceDatabase, comparisonDatabase);
                    }
                }
            }
        }

        // Use the comparison object for the drop statement to get the correct index name from the target database
        Index comparisonIndex = (Index) differences.getComparisonObject();
        if (comparisonIndex == null) {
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
            dropIndexChange.setCatalogName(comparisonSchema.getCatalogName());
            addIndexChange.setCatalogName(indexSchema.getCatalogName());
        }
        if (control.getIncludeSchema() && comparisonSchema != null && indexSchema != null) {
            dropIndexChange.setSchemaName(comparisonSchema.getName());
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

    protected DropIndexChange createDropIndexChange() {
        return new DropIndexChange();
    }

    protected CreateIndexChange createCreateIndexChange() {
        return new CreateIndexChange();
    }

    // Structural index equality is intentionally name-blind (IndexComparator), so a changed user
    // index covering the same columns as a constraint's backing index would otherwise be mistaken
    // for that backing index and delegate to the constraint generator, leaving the user index
    // unchanged. Delegate only for the constraint's actual backing index: named backing indexes
    // must name-match the changed index, and unnamed backing examples (created during snapshot
    // for PK/UCs without a stored backing index reference) are resolved against the stored
    // indexes on the same table before comparing names. A blanket rejection of unnamed examples
    // would stop delegation for true backing indexes, whose example is unnamed but whose stored
    // index is named.
    private boolean isBackingIndex(Index backingIndex, Index index, ObjectDifferences differences, Database comparisonDatabase, DatabaseObject constraint) {
        if ((backingIndex == null) || (index == null)) {
            return false;
        }
        if (backingIndex == index) {
            return true;
        }
        if (!DatabaseObjectComparatorFactory.getInstance().isSameObject(backingIndex, index, differences.getSchemaComparisons(), comparisonDatabase)) {
            return false;
        }
        if ((backingIndex.getName() != null) && (index.getName() != null)) {
            return DefaultDatabaseObjectComparator.nameMatches(backingIndex, index, comparisonDatabase);
        }
        if ((backingIndex.getName() == null) && (index.getName() != null)) {
            List<Index> candidates = storedIndexCandidates(backingIndex, index, differences, comparisonDatabase);
            if (!candidates.isEmpty()) {
                Index resolved = resolveStoredBackingIndex(candidates, backingIndex, constraint, comparisonDatabase);
                return (resolved != null) && ((resolved == index) || DefaultDatabaseObjectComparator.nameMatches(resolved, index, comparisonDatabase));
            }
            if ((backingIndex.isUnique() != null) && (index.isUnique() != null)
                    && !backingIndex.isUnique().equals(index.isUnique())) {
                return false;
            }
        }
        return true;
    }

    private List<Index> storedIndexCandidates(Index backingIndex, Index index, ObjectDifferences differences, Database comparisonDatabase) {
        List<Index> candidates = new ArrayList<>();
        if (!(index.getRelation() instanceof Table)) {
            return candidates;
        }
        for (Index candidate : ((Table) index.getRelation()).getIndexes()) {
            if ((candidate == null) || (candidate == backingIndex)) {
                continue;
            }
            if (DatabaseObjectComparatorFactory.getInstance().isSameObject(candidate, backingIndex, differences.getSchemaComparisons(), comparisonDatabase)) {
                candidates.add(candidate);
            }
        }
        return candidates;
    }

    private Index resolveStoredBackingIndex(List<Index> candidates, Index backingIndex, DatabaseObject constraint, Database comparisonDatabase) {
        List<Index> marked = new ArrayList<>();
        List<Index> unique = new ArrayList<>();
        for (Index candidate : candidates) {
            if (candidate.isAssociatedWith(Index.MARK_PRIMARY_KEY) || candidate.isAssociatedWith(Index.MARK_UNIQUE_CONSTRAINT)) {
                marked.add(candidate);
            }
            if (Boolean.TRUE.equals(candidate.isUnique())) {
                unique.add(candidate);
            }
        }
        List<Index> remaining = candidates;
        if (marked.size() == 1) {
            return marked.get(0);
        }
        if (!marked.isEmpty()) {
            remaining = marked;
        }
        if (Boolean.TRUE.equals(backingIndex.isUnique()) || ((backingIndex.isUnique() == null) && !unique.isEmpty())) {
            if (unique.isEmpty()) {
                return null;
            }
            remaining = unique;
        }
        if ((constraint != null) && (constraint.getName() != null)) {
            for (Index candidate : remaining) {
                if (DefaultDatabaseObjectComparator.nameMatches(candidate, constraint, comparisonDatabase)) {
                    return candidate;
                }
            }
        }
        // Multiple indistinguishable candidates (for example two unique indexes over the same
        // columns, neither marked nor named after the constraint) cannot be resolved safely:
        // return null so the caller falls back to index drop/create instead of guessing which
        // index owns the constraint and potentially delegating a user index by mistake.
        return (remaining.size() == 1) ? remaining.get(0) : null;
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
            if (isBackingIndex(comparisonConstraint.getBackingIndex(), comparisonIndex, differences, comparisonDatabase, comparisonConstraint)) {
                return comparisonConstraint;
            }
        }
        return null;
    }
}
