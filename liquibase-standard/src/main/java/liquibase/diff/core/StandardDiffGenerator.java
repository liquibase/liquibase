package liquibase.diff.core;

import liquibase.database.Database;
import liquibase.diff.DiffGenerator;
import liquibase.diff.DiffResult;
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
import liquibase.structure.core.Schema;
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

        for (Class<? extends DatabaseObject> typeToCompare : typesToCompare) {
            compareObjectType(typeToCompare, referenceSnapshot, comparisonSnapshot, diffResult);
        }
        diffResult.setComparedTypes(typesToCompare);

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

        String[] comparisonSchemaNames = new String[schemaComparisons.length];
        String[] referenceSchemaNames = new String[schemaComparisons.length];
        for (int i = 0; i < schemaComparisons.length; i++) {
            CompareControl.SchemaComparison schemaComparison = schemaComparisons[i];
            comparisonSchemaNames[i] = StringUtils.trimToEmpty(
                    schemaComparison.getComparisonSchema().standardize(comparisonDatabase).getSchemaName());
            referenceSchemaNames[i] = StringUtils.trimToEmpty(
                    schemaComparison.getReferenceSchema().standardize(comparisonDatabase).getSchemaName());
        }

        // Each comparison index participates in every mapping whose comparison or reference schema
        // matches it. Keep per-mapping pairing independent, but track matches across all mappings
        // so a comparison index matched under one mapping is not reported as unexpected under another.
        List<List<Index>> comparisonIndexesByMapping = new ArrayList<>(schemaComparisons.length);
        List<Set<Index>> explicitComparisonIndexesByMapping = new ArrayList<>(schemaComparisons.length);
        for (int i = 0; i < schemaComparisons.length; i++) {
            comparisonIndexesByMapping.add(new ArrayList<>());
            explicitComparisonIndexesByMapping.add(
                    Collections.newSetFromMap(new IdentityHashMap<Index, Boolean>()));
        }
        Set<Index> comparisonIndexesInScope =
                Collections.newSetFromMap(new IdentityHashMap<Index, Boolean>());
        for (Index comparisonObject : comparisonSnapshotIndexes) {
            Schema comparisonObjectSchema = comparisonObject.getSchema();
            if (comparisonObjectSchema == null) {
                comparisonIndexesInScope.add(comparisonObject);
                for (List<Index> comparisonIndexes : comparisonIndexesByMapping) {
                    comparisonIndexes.add(comparisonObject);
                }
                continue;
            }

            String comparisonObjectSchemaName = StringUtils.trimToEmpty(
                    comparisonObjectSchema.toCatalogAndSchema().standardize(comparisonDatabase).getSchemaName());
            boolean inScope = false;
            for (int i = 0; i < schemaComparisons.length; i++) {
                String schemaComparisonName1 = comparisonSchemaNames[i];
                String schemaComparisonName2 = referenceSchemaNames[i];
                String objectSchemaName = comparisonObjectSchemaName;
                if (objectSchemaName.isEmpty() && !schemaComparisonName1.isEmpty()
                        && !schemaComparisonName2.isEmpty()) {
                    objectSchemaName = StringUtils.trimToEmpty(comparisonObjectSchema.getName());
                }
                if (objectSchemaName.equalsIgnoreCase(schemaComparisonName1)
                        || objectSchemaName.equalsIgnoreCase(schemaComparisonName2)) {
                    comparisonIndexesByMapping.get(i).add(comparisonObject);
                    if (objectSchemaName.equalsIgnoreCase(schemaComparisonName1)) {
                        explicitComparisonIndexesByMapping.get(i).add(comparisonObject);
                    }
                    inScope = true;
                }
            }
            if (inScope) {
                comparisonIndexesInScope.add(comparisonObject);
            }
        }

        Set<Index> matchedComparisonIndexesAcrossMappings =
                Collections.newSetFromMap(new IdentityHashMap<Index, Boolean>());

        for (int schemaComparisonIndex = 0; schemaComparisonIndex < schemaComparisons.length; schemaComparisonIndex++) {
            CompareControl.SchemaComparison schemaComparison = schemaComparisons[schemaComparisonIndex];
            List<Index> referenceIndexes = new ArrayList<>();
            for (Index referenceObject : referenceSnapshotIndexes) {
                Schema referenceObjectSchema = referenceObject.getSchema();
                if ((referenceObjectSchema != null) && (referenceObjectSchema.getName() != null)) {
                    if (!StringUtils.trimToEmpty(
                            referenceObjectSchema.toCatalogAndSchema().standardize(referenceDatabase).getSchemaName())
                            .equalsIgnoreCase(
                                    StringUtils.trimToEmpty(schemaComparison.getReferenceSchema()
                                            .standardize(referenceDatabase).getSchemaName()))) {
                        continue;
                    }
                }
                referenceIndexes.add(referenceObject);
            }

            List<Index> comparisonIndexes = comparisonIndexesByMapping.get(schemaComparisonIndex);
            Set<Index> explicitComparisonIndexes = explicitComparisonIndexesByMapping.get(schemaComparisonIndex);

            referenceIndexes.sort(INDEX_MATCH_ORDER);
            // Prefer comparison indexes owned by this mapping's comparison schema over indexes
            // admitted only through the reference-schema fallback. This keeps reciprocal mappings
            // from selecting the same comparison index twice and missing drift in the other one.
            comparisonIndexes.sort((left, right) -> {
                boolean leftExplicit = explicitComparisonIndexes.contains(left);
                boolean rightExplicit = explicitComparisonIndexes.contains(right);
                if (leftExplicit != rightExplicit) {
                    return leftExplicit ? -1 : 1;
                }
                return INDEX_MATCH_ORDER.compare(left, right);
            });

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
                        matchedComparisonIndexesAcrossMappings.add(comparisonIndex);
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
                    matchedComparisonIndexesAcrossMappings.add(comparisonIndex);
                }
            }

            for (Index referenceIndex : referenceIndexes) {
                Index comparisonIndex = matches.get(referenceIndex);
                if (comparisonIndex == null) {
                    diffResult.addMissingObject(referenceIndex);
                } else {
                    ObjectDifferences differences = DatabaseObjectComparatorFactory.getInstance()
                            .findDifferences(referenceIndex, comparisonIndex, comparisonDatabase, diffResult.getCompareControl());
                    if (differences.hasDifferences()) {
                        diffResult.addChangedObject(referenceIndex, differences);
                    }
                }
            }
        }

        // Emit unexpected indexes only after every mapping has been matched, and only when there
        // is no reference counterpart. A comparison index can be a valid match that another pairing
        // choice left unselected, so pairing selection alone must not justify a drop.
        Map<String, List<Index>> referenceIndexesByName = new HashMap<>();
        for (Index referenceIndex : referenceSnapshotIndexes) {
            if (referenceIndex.getName() != null) {
                referenceIndexesByName.computeIfAbsent(indexNameKey(referenceIndex, comparisonDatabase),
                        key -> new ArrayList<>()).add(referenceIndex);
            }
        }
        for (Index comparisonIndex : comparisonIndexesInScope) {
            if (!matchedComparisonIndexesAcrossMappings.contains(comparisonIndex)
                    && !hasReferenceCounterpart(comparisonIndex, referenceIndexesByName,
                            referenceSnapshotIndexes, schemaComparisons, comparisonDatabase)) {
                diffResult.addUnexpectedObject(comparisonIndex);
            }
        }
    }

    private static boolean hasReferenceCounterpart(Index comparisonIndex,
                                                   Map<String, List<Index>> referenceIndexesByName,
                                                   Set<Index> referenceIndexes,
                                                   CompareControl.SchemaComparison[] schemaComparisons,
                                                   Database database) {
        if (comparisonIndex.getName() != null) {
            List<Index> candidates =
                    referenceIndexesByName.get(indexNameKey(comparisonIndex, database));
            if (candidates == null) {
                return false;
            }
            for (Index referenceIndex : candidates) {
                if ((referenceIndex.getClass() == comparisonIndex.getClass())
                        && DefaultDatabaseObjectComparator.nameMatches(referenceIndex, comparisonIndex, database)
                        && isSameIndex(referenceIndex, comparisonIndex, schemaComparisons, database)) {
                    return true;
                }
            }
            return false;
        }
        for (Index referenceIndex : referenceIndexes) {
            if ((referenceIndex.getClass() == comparisonIndex.getClass())
                    && isSameIndex(referenceIndex, comparisonIndex, schemaComparisons, database)) {
                return true;
            }
        }
        return false;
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
