package liquibase.diff.output;

import liquibase.CatalogAndSchema;
import liquibase.ContextExpression;
import liquibase.Labels;
import liquibase.database.Database;
import liquibase.database.InternalDatabase;
import liquibase.database.ObjectQuotingStrategy;
import liquibase.database.core.H2Database;
import liquibase.diff.IndexTarget;
import liquibase.diff.compare.CompareControl;
import liquibase.diff.compare.DatabaseObjectComparatorFactory;
import liquibase.diff.compare.core.DefaultDatabaseObjectComparator;
import liquibase.diff.output.changelog.ChangeGeneratorFactory;
import liquibase.diff.output.changelog.core.MissingDataExternalFileChangeGenerator;
import liquibase.servicelocator.LiquibaseService;
import liquibase.structure.DatabaseObject;
import liquibase.structure.DatabaseObjectCollection;
import liquibase.structure.core.Index;
import liquibase.structure.core.Schema;
import lombok.Getter;
import lombok.Setter;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class DiffOutputControl {

    private final Set<CatalogAndSchema> includeSchemas = new HashSet<>();

    private boolean includeSchema;
    private boolean includeCatalog;
    private boolean includeTablespace;
    private boolean qualifyNonDefaultIndexCatalogs;
    private boolean qualifyNonDefaultIndexSchemas;

    @Getter
    @Setter
    private boolean isReplaceIfExistsSet = false;

    @Getter
    @Setter
    private String excludeObjects;
    @Getter
    @Setter
    private String includeObjects;

    private CompareControl.SchemaComparison[] schemaComparisons;

    private final HandledObjects alreadyHandledMissing = new HandledObjects();
    private final HandledObjects alreadyHandledUnexpected = new HandledObjects();
    private final HandledObjects alreadyHandledChanged = new HandledObjects();
    private ObjectQuotingStrategy objectQuotingStrategy;

    private ContextExpression context;
    private Labels labels;

    private ObjectChangeFilter objectChangeFilter;
    private boolean respectSchemaAndCatalogCase = false;
    // Some JDBC drivers call 'Catalogs' 'Schemas'
    private boolean considerCatalogsAsSchemas = false;

    public DiffOutputControl() {
        includeSchema = true;
        includeCatalog = true;
        includeTablespace = true;
    }

    public DiffOutputControl(boolean includeCatalog, boolean includeSchema, boolean includeTablespace, CompareControl.SchemaComparison[] schemaComparisons) {
        this.includeSchema = includeSchema;
        this.includeCatalog = includeCatalog;
        this.includeTablespace = includeTablespace;
        this.schemaComparisons = schemaComparisons;
    }

    public CompareControl.SchemaComparison[] getSchemaComparisons() {
        return schemaComparisons;
    }

    public boolean getIncludeSchema() {
        return includeSchema;
    }

    public DiffOutputControl setIncludeSchema(boolean includeSchema) {
        this.includeSchema = includeSchema;
        return this;
    }

    public boolean getIncludeCatalog() {
        return includeCatalog;
    }

    public DiffOutputControl setIncludeCatalog(boolean includeCatalog) {
        this.includeCatalog = includeCatalog;
        return this;
    }

    /**
     * Resolves a reference namespace to the comparison destination for generated changes. Without
     * mappings the reference is kept, as it always was. With mappings a paired comparison object
     * wins; otherwise the last forward mapping wins.
     */
    public Schema resolveSchema(Schema reference, Schema comparison, Database referenceDatabase,
                                Database comparisonDatabase) {
        CompareControl.SchemaComparison[] mappings = schemaComparisons;
        if (mappings == null || mappings.length == 0 || reference == null) {
            return reference;
        }
        if (comparison != null) {
            return comparison;
        }
        CatalogAndSchema source = reference.toCatalogAndSchema();
        Schema selected = null;
        for (CompareControl.SchemaComparison mapping : mappings) {
            if (mapping.getReferenceSchema().equals(source, referenceDatabase)) {
                selected = IndexTarget.resolve(mapping.getComparisonSchema(), comparisonDatabase);
            }
        }
        return selected == null ? reference : selected;
    }

    /** Preserve a non-default destination for index changes when the command omitted the corresponding option. */
    public void setQualifyNonDefaultIndexes(boolean catalogs, boolean schemas) {
        qualifyNonDefaultIndexCatalogs = catalogs;
        qualifyNonDefaultIndexSchemas = schemas;
    }

    public boolean includeTargetCatalog(Schema target, Database database) {
        return getIncludeCatalog() || (qualifyNonDefaultIndexCatalogs && target.getCatalogName() != null
                && !target.getCatalogName().equals(database.getDefaultCatalogName()));
    }

    public boolean includeTargetSchema(Schema target, Database database) {
        return getIncludeSchema() || (qualifyNonDefaultIndexSchemas && database.supports(Schema.class)
                && target.getName() != null && !target.getName().equals(database.getDefaultSchemaName()));
    }

    public boolean getIncludeTablespace() {
        return includeTablespace;
    }

    public DiffOutputControl setIncludeTablespace(boolean includeTablespace) {
        this.includeTablespace = includeTablespace;
        return this;
    }

    public DiffOutputControl setDataDir(String dataDir) {

        if (dataDir != null) {
            ChangeGeneratorFactory.getInstance().register(new MissingDataExternalFileChangeGenerator(dataDir));
        }
        return this;
    }

    public void setAlreadyHandledMissing(DatabaseObject missingObject) {
        this.alreadyHandledMissing.add(missingObject);
    }

    public boolean alreadyHandledMissing(DatabaseObject missingObject, Database accordingTo) {
        return isAlreadyHandled(alreadyHandledMissing, missingObject, accordingTo);
    }

    public void setAlreadyHandledUnexpected(DatabaseObject unexpectedObject) {
        this.alreadyHandledUnexpected.add(unexpectedObject);
    }

    public boolean alreadyHandledUnexpected(DatabaseObject unexpectedObject, Database accordingTo) {
        return isAlreadyHandled(alreadyHandledUnexpected, unexpectedObject, accordingTo);
    }

    public void setAlreadyHandledChanged(DatabaseObject changedObject) {
        this.alreadyHandledChanged.add(changedObject);
    }

    /** An unnamed constraint index acknowledges unnamed indexes, not every named index on its columns. */
    public void setAlreadyHandledChangedBackingIndex(Index backingIndex) {
        if (backingIndex != null && backingIndex.getName() == null) {
            alreadyHandledChanged.objects.add(backingIndex);
        } else if (backingIndex != null) {
            setAlreadyHandledChanged(backingIndex);
        }
    }

    public boolean alreadyHandledChanged(DatabaseObject changedObject, Database accordingTo) {
        return isAlreadyHandled(alreadyHandledChanged, changedObject, accordingTo);
    }

    /**
     * IndexComparator intentionally treats indexes with different names as equal when they cover the
     * same columns. That is useful for diffing, but a separately named index is a distinct index in
     * the changelog: only an index with the same name (or an unnamed, column-based marker added by
     * the changed-object generators) may suppress it.
     */
    private boolean isAlreadyHandled(HandledObjects handledObjects, DatabaseObject object, Database accordingTo) {
        if (!(object instanceof Index) || object.getName() == null) {
            return handledObjects.objects.contains(object, schemaComparisons);
        }
        Index index = (Index) object;
        Database nameDatabase = (accordingTo != null) ? accordingTo : new DatabaseForHash();
        String key = handledIndexNameKey(index.getName());
        Set<Index> namedCandidates = handledObjects.namedIndexes.get(key);
        if (namedCandidates != null) {
            for (Index handledIndex : namedCandidates) {
                if (matchesHandledIndex(handledIndex, index, nameDatabase)) {
                    return true;
                }
            }
        }
        // Database identifier correction can collapse names that differ under plain case folding,
        // for example through full Unicode upper/lower mappings. Keep the common ASCII path O(1)
        // and scan only when a name might need that correction.
        if (handledObjects.hasNonAsciiNamedIndexes || containsNonAscii(index.getName())) {
            for (Map.Entry<String, Set<Index>> entry : handledObjects.namedIndexes.entrySet()) {
                if (key.equals(entry.getKey())) {
                    continue;
                }
                for (Index handledIndex : entry.getValue()) {
                    if (matchesHandledIndex(handledIndex, index, nameDatabase)) {
                        return true;
                    }
                }
            }
        }
        Index unnamedIndex = handledObjects.unnamedIndexes.get(index, schemaComparisons);
        return (unnamedIndex != null) && (unnamedIndex.getClass() == index.getClass());
    }

    private boolean matchesHandledIndex(Index handledIndex, Index index, Database nameDatabase) {
        // Handled objects are tracked within one side of the diff (all reference or all comparison
        // objects). Cross-database schema mappings can make distinct same-side schemas compare as
        // equal, which would let one acknowledged index suppress another independently handled one.
        return (handledIndex.getClass() == index.getClass())
                && DefaultDatabaseObjectComparator.nameMatches(handledIndex, index, nameDatabase)
                && DatabaseObjectComparatorFactory.getInstance().isSameObject(
                        handledIndex, index, null, new DatabaseForHash());
    }

    private static boolean containsNonAscii(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 0x7F) {
                return true;
            }
        }
        return false;
    }

    private static String handledIndexNameKey(String name) {
        return DefaultDatabaseObjectComparator.foldCase(name.trim());
    }

    private static class HandledObjects {
        private final DatabaseObjectCollection objects = new DatabaseObjectCollection(new DatabaseForHash());
        private final DatabaseObjectCollection unnamedIndexes = new DatabaseObjectCollection(new DatabaseForHash());
        private final Map<String, Set<Index>> namedIndexes = new ConcurrentHashMap<>();
        private volatile boolean hasNonAsciiNamedIndexes;

        private void add(DatabaseObject object) {
            objects.add(object);
            if (object instanceof Index) {
                Index index = (Index) object;
                if (index.getName() == null) {
                    unnamedIndexes.add(index);
                } else {
                    if (containsNonAscii(index.getName())) {
                        hasNonAsciiNamedIndexes = true;
                    }
                    namedIndexes.computeIfAbsent(handledIndexNameKey(index.getName()),
                            key -> ConcurrentHashMap.newKeySet()).add(index);
                }
            }
        }
    }

    public DiffOutputControl addIncludedSchema(Schema schema) {
        this.includeSchemas.add(schema.toCatalogAndSchema());
        return this;
    }

    public DiffOutputControl addIncludedSchema(CatalogAndSchema schema) {
        this.includeSchemas.add(schema);
        return this;
    }

    public boolean shouldOutput(DatabaseObject object, Database accordingTo) {
        if (!includeSchemas.isEmpty()) {
            Schema schema = object.getSchema();
            if (schema == null) {
                return true;
            }
            CatalogAndSchema objectCatalogAndSchema = schema.toCatalogAndSchema().standardize(accordingTo);
            for (CatalogAndSchema catalogAndSchema : includeSchemas) {
                CatalogAndSchema stdCatalogAndSchema = catalogAndSchema.standardize(accordingTo);
                if (objectCatalogAndSchema.equals(stdCatalogAndSchema, accordingTo)) {
                    return true;
                }
            }
            return false;
        } else {
            return true;
        }
    }

    public ObjectChangeFilter getObjectChangeFilter() {
        return objectChangeFilter;
    }

    public DiffOutputControl setObjectChangeFilter(ObjectChangeFilter objectChangeFilter) {
        this.objectChangeFilter = objectChangeFilter;
        return this;
    }

    public ContextExpression getContext() {
        return context;
    }

    public DiffOutputControl setContext(ContextExpression contextExpression) {
        this.context = contextExpression;
        return this;
    }

    public Labels getLabels() {
        return labels;
    }

    public DiffOutputControl setLabels(Labels labels) {
        this.labels = labels;
        return this;
    }

    public ObjectQuotingStrategy getObjectQuotingStrategy() {
        return objectQuotingStrategy;
    }

    public DiffOutputControl setObjectQuotingStrategy(ObjectQuotingStrategy objectQuotingStrategy) {
        this.objectQuotingStrategy = objectQuotingStrategy;
        return this;
    }

    @LiquibaseService(skip = true)
    private static class DatabaseForHash extends H2Database implements InternalDatabase {
        @Override
        public boolean isCaseSensitive() {
            return true;
        }
    }

    public boolean shouldRespectSchemaAndCatalogCase() {
        return respectSchemaAndCatalogCase;
    }

    public void setRespectSchemaAndCatalogCase(boolean respectSchemaAndCatalogCase) {
        this.respectSchemaAndCatalogCase = respectSchemaAndCatalogCase;
    }

    public boolean considerCatalogsAsSchemas() {
        return considerCatalogsAsSchemas;
    }

    public void setConsiderCatalogsAsSchemas(boolean considerCatalogsAsSchemas) {
        this.considerCatalogsAsSchemas = considerCatalogsAsSchemas;
    }
}
