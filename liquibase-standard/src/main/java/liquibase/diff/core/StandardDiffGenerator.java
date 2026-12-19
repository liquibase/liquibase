package liquibase.diff.core;

import liquibase.CatalogAndSchema;
import liquibase.database.Database;
import liquibase.diff.DiffGenerator;
import liquibase.diff.DiffResult;
import liquibase.diff.IndexTarget;
import liquibase.diff.ObjectDifferences;
import liquibase.diff.StringDiff;
import liquibase.diff.compare.CompareControl;
import liquibase.diff.compare.DatabaseObjectComparatorFactory;
import liquibase.diff.compare.core.DefaultDatabaseObjectComparator;
import liquibase.exception.DatabaseException;
import liquibase.exception.UnexpectedLiquibaseException;
import liquibase.snapshot.DatabaseSnapshot;
import liquibase.snapshot.EmptyDatabaseSnapshot;
import liquibase.snapshot.InvalidExampleException;
import liquibase.structure.DatabaseObject;
import liquibase.structure.core.Column;
import liquibase.structure.core.Index;
import liquibase.structure.core.Relation;
import liquibase.structure.core.Schema;
import liquibase.structure.core.Table;
import liquibase.structure.core.View;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class StandardDiffGenerator implements DiffGenerator {

    @Override
    public int getPriority() {
        return PRIORITY_DEFAULT;
    }

    @Override
    public boolean supports(Database referenceDatabase, Database comparisonDatabase) {
        return true;
    }

    @Override
    public DiffResult compare(DatabaseSnapshot referenceSnapshot, DatabaseSnapshot comparisonSnapshot, CompareControl compareControl) throws DatabaseException {

        if (comparisonSnapshot == null) {
            try {
                comparisonSnapshot = new EmptyDatabaseSnapshot(referenceSnapshot.getDatabase()); //, compareControl.toSnapshotControl(CompareControl.DatabaseRole.REFERENCE));
            } catch (InvalidExampleException e) {
                throw new UnexpectedLiquibaseException(e);
            }
        }

        DiffResult diffResult = new DiffResult(referenceSnapshot, comparisonSnapshot, compareControl);
        checkVersionInfo(referenceSnapshot, comparisonSnapshot, diffResult);

        // Narrow a copy: the compare control can be shared (CompareControl.STANDARD) and must keep its full set
        // for the next diff. The narrowed set is kept on the result, where the reports read it.
        Set<Class<? extends DatabaseObject>> typesToCompare = new HashSet<>(compareControl.getComparedTypes());
        typesToCompare.retainAll(referenceSnapshot.getSnapshotControl().getTypesToInclude());
        typesToCompare.retainAll(comparisonSnapshot.getSnapshotControl().getTypesToInclude());
        diffResult.setComparedTypes(typesToCompare);

        for (Class<? extends DatabaseObject> typeToCompare : typesToCompare) {
            compareObjectType(typeToCompare, referenceSnapshot, comparisonSnapshot, diffResult);
        }

        return diffResult;
    }

    private void compareIndexes(DatabaseSnapshot referenceSnapshot, DatabaseSnapshot comparisonSnapshot, DiffResult diffResult) {
        Database comparisonDatabase = comparisonSnapshot.getDatabase();
        Database referenceDatabase = referenceSnapshot.getDatabase();
        CompareControl.SchemaComparison[] schemaComparisons = diffResult.getCompareControl().getSchemaComparisons();
        if (schemaComparisons == null) {
            return;
        }

        Set<Index> referenceSnapshotIndexes = referenceSnapshot.get(Index.class);
        Set<Index> comparisonSnapshotIndexes = comparisonSnapshot.get(Index.class);

        Set<Index> comparisonIndexesInScope =
                Collections.newSetFromMap(new IdentityHashMap<Index, Boolean>());
        Set<Index> comparisonIndexesWithCounterpart =
                Collections.newSetFromMap(new IdentityHashMap<Index, Boolean>());

        boolean useTargetKeys = IndexTarget.usesTargetKeys(schemaComparisons, referenceDatabase, comparisonDatabase);
        for (CompareControl.SchemaComparison mapping : schemaComparisons) {
            // A physical index outside this mapping's target cannot satisfy a missing index or
            // authorize a drop, even if its schema happens to match the reference schema.
            List<Index> referenceIndexes = indexesInSchema(referenceSnapshotIndexes,
                    mapping.getReferenceSchema(), referenceDatabase);
            List<Index> comparisonIndexes = indexesInSchema(comparisonSnapshotIndexes,
                    mapping.getComparisonSchema(), comparisonDatabase);
            comparisonIndexesInScope.addAll(comparisonIndexes);

            Map<Index, Index> matches = new IdentityHashMap<>();
            Set<Index> matchedComparisonIndexes =
                    Collections.newSetFromMap(new IdentityHashMap<Index, Boolean>());

            Map<String, List<Index>> comparisonsByName = new HashMap<>();
            for (Index comparisonIndex : comparisonIndexes) {
                if (comparisonIndex.getName() != null) {
                    comparisonsByName.computeIfAbsent(indexNameKey(comparisonIndex, comparisonDatabase),
                            key -> new LinkedList<>()).add(comparisonIndex);
                }
            }

            // Exact names take precedence so that a column-based fallback cannot consume an index
            // that another reference index matches by name.
            for (Index referenceIndex : referenceIndexes) {
                if (referenceIndex.getName() == null) {
                    continue;
                }
                List<Index> candidates = comparisonsByName.get(indexNameKey(referenceIndex, comparisonDatabase));
                if (candidates == null) {
                    continue;
                }
                Iterator<Index> candidateIterator = candidates.iterator();
                while (candidateIterator.hasNext()) {
                    Index comparisonIndex = candidateIterator.next();
                    if (isSameNamedIndex(referenceIndex, comparisonIndex, comparisonDatabase, schemaComparisons)) {
                        matches.put(referenceIndex, comparisonIndex);
                        matchedComparisonIndexes.add(comparisonIndex);
                        candidateIterator.remove();
                        break;
                    }
                }
            }

            // Column-based matching is preserved for remaining indexes, but each comparison index
            // can only satisfy one reference index. Buckets keep this linear in the common case
            // instead of comparing every reference index to every comparison index.
            Map<String, List<Index>> comparisonsByColumns = new HashMap<>();
            List<Index> unnamedComparisons = new LinkedList<>();
            List<Index> unnamedComparisonsWithNullRelation = new LinkedList<>();
            List<Index> unnamedComparisonsWithoutColumns = new LinkedList<>();
            for (Index comparisonIndex : comparisonIndexes) {
                if (matchedComparisonIndexes.contains(comparisonIndex)) {
                    continue;
                }
                comparisonsByColumns.computeIfAbsent(columnMatchKey(comparisonIndex, comparisonDatabase),
                        key -> new LinkedList<>()).add(comparisonIndex);
                if (comparisonIndex.getName() == null) {
                    unnamedComparisons.add(comparisonIndex);
                    if (comparisonIndex.getRelation() == null) {
                        unnamedComparisonsWithNullRelation.add(comparisonIndex);
                    }
                    if (comparisonIndex.getColumns().isEmpty()) {
                        unnamedComparisonsWithoutColumns.add(comparisonIndex);
                    }
                }
            }

            for (Index referenceIndex : referenceIndexes) {
                if (matches.containsKey(referenceIndex)) {
                    continue;
                }
                Index comparisonIndex = null;
                if (referenceIndex.getName() == null) {
                    // Unnamed indexes compare by columns, and the comparator ignores the table
                    // relation if either side has none.
                    if ((referenceIndex.getRelation() == null) || referenceIndex.getColumns().isEmpty()) {
                        Iterator<Index> candidateIterator = unnamedComparisons.iterator();
                        while (candidateIterator.hasNext()) {
                            Index candidate = candidateIterator.next();
                            if (!matchedComparisonIndexes.contains(candidate)
                                    && isSameIndex(referenceIndex, candidate, schemaComparisons, comparisonDatabase)) {
                                comparisonIndex = candidate;
                                candidateIterator.remove();
                                break;
                            }
                        }
                    } else {
                        comparisonIndex = findFallbackMatch(referenceIndex, matchedComparisonIndexes,
                                schemaComparisons, comparisonDatabase,
                                comparisonsByColumns.get(columnMatchKey(referenceIndex, comparisonDatabase)),
                                unnamedComparisonsWithNullRelation, unnamedComparisonsWithoutColumns);
                    }
                } else if (!referenceIndex.getColumns().isEmpty()) {
                    comparisonIndex = findFallbackMatch(referenceIndex, matchedComparisonIndexes,
                            schemaComparisons, comparisonDatabase,
                            comparisonsByColumns.get(columnMatchKey(referenceIndex, comparisonDatabase)));
                }
                if (comparisonIndex != null) {
                    matches.put(referenceIndex, comparisonIndex);
                    matchedComparisonIndexes.add(comparisonIndex);
                }
            }

            comparisonIndexesWithCounterpart.addAll(matchedComparisonIndexes);
            // An unselected candidate may still have a valid counterpart, but only in a
            // reference schema mapped to this target. Never search unrelated mappings.
            if (matchedComparisonIndexes.size() < comparisonIndexes.size()) {
                collectOtherCounterparts(referenceIndexes, comparisonIndexes, comparisonIndexesWithCounterpart,
                        schemaComparisons, comparisonDatabase);
            }
            Schema target = useTargetKeys ? IndexTarget.resolve(mapping.getComparisonSchema(), comparisonDatabase) : null;
            for (Index referenceIndex : referenceIndexes) {
                Index comparisonIndex = matches.get(referenceIndex);
                if (comparisonIndex == null) {
                    // A target that has no table yet is created once, from the reference table, so
                    // every target of that table must produce the same index result instead of one
                    // qualified create per target. Without a scheduled table create, keep the
                    // selected target: an index-only comparison must not redirect the create to a
                    // target that already has the index.
                    if ((target != null)
                            && diffResult.getComparedTypes().contains(Table.class)
                            && !hasTable(comparisonSnapshot, referenceIndex, target, comparisonDatabase)
                            && (comparisonSnapshot.get(referenceIndex.getRelation()) == null)) {
                        // The table is created once, at its own resolved destination. Key the
                        // index there so its marker and qualification follow that create.
                        diffResult.addMissingObject(IndexTarget.inSchema(referenceIndex,
                                IndexTarget.resolveReference(referenceIndex.getRelation().getSchema(),
                                        schemaComparisons, referenceDatabase, comparisonDatabase)));
                    } else {
                        diffResult.addMissingObject(IndexTarget.inSchema(referenceIndex, target));
                    }
                } else {
                    ObjectDifferences differences = DatabaseObjectComparatorFactory.getInstance()
                            .findDifferences(referenceIndex, comparisonIndex, comparisonDatabase, diffResult.getCompareControl());
                    if (differences.hasDifferences()) {
                        diffResult.addChangedObject(IndexTarget.inSchema(referenceIndex, target), differences);
                    }
                }
            }
        }

        // An index matched by any mapping into its schema must not be dropped.
        comparisonIndexesInScope.removeAll(comparisonIndexesWithCounterpart);
        comparisonIndexesInScope.forEach(diffResult::addUnexpectedObject);
    }

    private static boolean hasTable(DatabaseSnapshot snapshot, Index index, Schema target, Database database) {
        Relation relation = index.getRelation();
        if (relation == null) {
            return false;
        }
        Relation example = (relation instanceof View) ? new View() : new Table();
        example.setName(relation.getName()).setSchema(target);
        // Exact identity: a table in another target must not count as this target's table.
        for (DatabaseObject existing : snapshot.get(relation.getClass())) {
            if (DatabaseObjectComparatorFactory.getInstance()
                    .isSameObject(existing, example, null, database)) {
                return true;
            }
        }
        return false;
    }

    private static void collectOtherCounterparts(List<Index> referenceIndexes, List<Index> comparisonIndexes,
                                                Set<Index> counterparts, CompareControl.SchemaComparison[] schemaComparisons,
                                                Database database) {
        Map<String, List<Index>> referenceIndexesByName = new HashMap<>();
        for (Index referenceIndex : referenceIndexes) {
            if (referenceIndex.getName() != null) {
                referenceIndexesByName.computeIfAbsent(indexNameKey(referenceIndex, database),
                        key -> new ArrayList<>()).add(referenceIndex);
            }
        }
        for (Index candidate : comparisonIndexes) {
            if (counterparts.contains(candidate)) {
                continue;
            }
            List<Index> possible = candidate.getName() == null ? referenceIndexes
                    : referenceIndexesByName.getOrDefault(indexNameKey(candidate, database), Collections.emptyList());
            for (Index reference : possible) {
                if (reference.getClass() == candidate.getClass()
                        && (candidate.getName() == null || DefaultDatabaseObjectComparator.nameMatches(reference, candidate, database))
                        && isSameIndex(reference, candidate, schemaComparisons, database)) {
                    counterparts.add(candidate);
                    break;
                }
            }
        }
    }

    private static List<Index> indexesInSchema(Set<Index> indexes, CatalogAndSchema scope, Database database) {
        List<Index> result = new ArrayList<>();
        for (Index index : indexes) {
            Schema schema = index.getSchema();
            if (schema == null || scope.equals(schema.toCatalogAndSchema(), database)) {
                result.add(index);
            }
        }
        result.sort(INDEX_MATCH_ORDER);
        return result;
    }

    private static final Comparator<Index> INDEX_MATCH_ORDER =
            Comparator.comparing(StandardDiffGenerator::indexSortKey);

    private boolean isSameNamedIndex(Index referenceIndex, Index comparisonIndex, Database database,
                                     CompareControl.SchemaComparison[] schemaComparisons) {
        return DefaultDatabaseObjectComparator.nameMatches(referenceIndex, comparisonIndex, database)
                && isSameIndex(referenceIndex, comparisonIndex, schemaComparisons, database);
    }

    private static boolean isSameIndex(Index referenceIndex, Index comparisonIndex,
                                       CompareControl.SchemaComparison[] schemaComparisons, Database database) {
        return DatabaseObjectComparatorFactory.getInstance().isSameObject(
                referenceIndex, comparisonIndex, schemaComparisons, database);
    }

    @SafeVarargs
    private static Index findFallbackMatch(Index referenceIndex, Set<Index> matchedComparisonIndexes,
                                           CompareControl.SchemaComparison[] schemaComparisons, Database database,
                                           List<Index>... candidateLists) {
        for (List<Index> candidates : candidateLists) {
            if (candidates == null) {
                continue;
            }
            Iterator<Index> candidateIterator = candidates.iterator();
            while (candidateIterator.hasNext()) {
                Index candidate = candidateIterator.next();
                if (!matchedComparisonIndexes.contains(candidate)
                        && isSameIndex(referenceIndex, candidate, schemaComparisons, database)) {
                    candidateIterator.remove();
                    return candidate;
                }
            }
        }
        return null;
    }

    private static String indexNameKey(Index index, Database database) {
        return normalizeIdentifier(index.getName(), index.getClass(), database);
    }

    private static String normalizeIdentifier(String name, Class<? extends DatabaseObject> objectType,
                                              Database database) {
        if (name == null) {
            return "";
        }
        String correctedName = database.correctObjectName(name, objectType);
        if (correctedName == null) {
            return "";
        }
        return database.isCaseSensitive() ? correctedName : DefaultDatabaseObjectComparator.foldCase(correctedName);
    }

    private static String rawNormalizeName(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private static String relationKey(Index index, Database database) {
        if (index.getRelation() == null) {
            return "";
        }
        return normalizeIdentifier(index.getRelation().getName(), index.getRelation().getClass(), database);
    }

    private static String columnMatchKey(Index index, Database database) {
        return relationKey(index, database) + '\u0000' + columnSignature(index, database);
    }

    private static String columnSignature(Index index, Database database) {
        StringBuilder key = new StringBuilder();
        for (Column column : index.getColumns()) {
            if (column == null) {
                key.append("<null>");
            } else {
                key.append(normalizeIdentifier(column.getName(), Column.class, database));
                key.append('|');
                key.append(Boolean.TRUE.equals(column.getComputed()) ? '1' : '0');
                key.append(Boolean.TRUE.equals(column.getIncluded()) ? '1' : '0');
                key.append(Boolean.TRUE.equals(column.getDescending()) ? '1' : '0');
            }
            key.append('\u0001');
        }
        return key.toString();
    }

    private static String rawRelationKey(Index index) {
        if (index.getRelation() == null) {
            return "";
        }
        return rawNormalizeName(StringUtils.trimToEmpty(index.getRelation().getName()));
    }

    private static String rawColumnSignature(Index index) {
        StringBuilder key = new StringBuilder();
        for (Column column : index.getColumns()) {
            if (column == null) {
                key.append("<null>");
            } else {
                key.append(rawNormalizeName(StringUtils.trimToEmpty(column.getName())));
                key.append('|');
                key.append(Boolean.TRUE.equals(column.getComputed()) ? '1' : '0');
                key.append(Boolean.TRUE.equals(column.getIncluded()) ? '1' : '0');
                key.append(Boolean.TRUE.equals(column.getDescending()) ? '1' : '0');
            }
            key.append('\u0001');
        }
        return key.toString();
    }

    private static String indexSortKey(Index index) {
        Schema schema = index.getSchema();
        String schemaKey = (schema == null) ? ""
                : StringUtils.trimToEmpty(schema.getCatalogName()) + '\u0000' + StringUtils.trimToEmpty(schema.getName());
        return schemaKey + '\u0000'
                + rawRelationKey(index) + '\u0000'
                + StringUtils.trimToEmpty(index.getName()) + '\u0000'
                + String.valueOf(index.isUnique()) + '\u0000'
                + String.valueOf(index.getClustered()) + '\u0000'
                + StringUtils.trimToEmpty(index.getUsing()) + '\u0000'
                + StringUtils.trimToEmpty(index.getTablespace()) + '\u0000'
                + rawColumnSignature(index) + '\u0000'
                + index.toString();
    }

    protected void checkVersionInfo(DatabaseSnapshot referenceSnapshot, DatabaseSnapshot comparisonSnapshot, DiffResult diffResult) throws DatabaseException {

        if ((comparisonSnapshot != null) && (comparisonSnapshot.getDatabase() != null)) {
            diffResult.setProductNameDiff(new StringDiff(referenceSnapshot.getDatabase().getDatabaseProductName(), comparisonSnapshot.getDatabase().getDatabaseProductName()));
            diffResult.setProductVersionDiff(new StringDiff(referenceSnapshot.getDatabase().getDatabaseProductVersion(), comparisonSnapshot.getDatabase().getDatabaseProductVersion()));
        }

    }

    protected <T extends DatabaseObject> void compareObjectType(Class<T> type, DatabaseSnapshot referenceSnapshot, DatabaseSnapshot comparisonSnapshot, DiffResult diffResult) {

        if (Index.class.equals(type)) {
            compareIndexes(referenceSnapshot, comparisonSnapshot, diffResult);
            return;
        }

        Database comparisonDatabase = comparisonSnapshot.getDatabase();
        Database referenceDatabase = referenceSnapshot.getDatabase();

        CompareControl.SchemaComparison[] schemaComparisons = diffResult.getCompareControl().getSchemaComparisons();
        if (schemaComparisons != null) {
            for (CompareControl.SchemaComparison schemaComparison : schemaComparisons) {
                for (T referenceObject : referenceSnapshot.get(type)) {
                    Schema referenceObjectSchema = referenceObject.getSchema();
                    if ((referenceObjectSchema != null) && (referenceObjectSchema.getName() != null)) { //don't filter out null-named schemas. May actually be catalog-level objects that should be included
                        if (!StringUtils.trimToEmpty(
                            referenceObjectSchema.toCatalogAndSchema().standardize(referenceDatabase).getSchemaName())
                            .equalsIgnoreCase(
                                StringUtils.trimToEmpty(schemaComparison.getReferenceSchema()
                                .standardize(referenceDatabase).getSchemaName()))) {
                            continue;
                        }
                    }
                    T comparisonObject = comparisonSnapshot.get(referenceObject);
                    if (comparisonObject == null) {
                        diffResult.addMissingObject(referenceObject);
                    } else {
                        ObjectDifferences differences = DatabaseObjectComparatorFactory.getInstance().findDifferences(referenceObject, comparisonObject, comparisonDatabase, diffResult.getCompareControl());
                        if (differences.hasDifferences()) {
                            diffResult.addChangedObject(referenceObject, differences);
                        }
                    }
                }
                //
                for (T comparisonObject : comparisonSnapshot.get(type)) {
                    Schema comparisonObjectSchema = comparisonObject.getSchema();
                    if (comparisonObjectSchema != null) {
                        String comparisonObjectSchemaName = StringUtils.trimToEmpty(comparisonObjectSchema.toCatalogAndSchema().standardize(comparisonDatabase).getSchemaName());
                        String schemaComparisonName1 = StringUtils.trimToEmpty(schemaComparison.getComparisonSchema().standardize(comparisonDatabase).getSchemaName());
                        String schemaComparisonName2 = StringUtils.trimToEmpty(schemaComparison.getReferenceSchema().standardize(comparisonDatabase).getSchemaName());

                        if (comparisonObjectSchemaName.isEmpty() && !schemaComparisonName1.isEmpty() && !schemaComparisonName2.isEmpty()) {
                            comparisonObjectSchemaName = StringUtils.trimToEmpty(comparisonObjectSchema.getName());
                        }
                        if (!(comparisonObjectSchemaName.equalsIgnoreCase(schemaComparisonName1) || comparisonObjectSchemaName.equals(schemaComparisonName2))) {
                            continue;
                        }
                    }

                    if (referenceSnapshot.get(comparisonObject) == null) {
                        diffResult.addUnexpectedObject(comparisonObject);
                    }
                }
            }

            //todo: add logic for when container is missing or unexpected also
        }

    }
}
