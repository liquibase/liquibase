package liquibase.diff.output.changelog.core;

import liquibase.CatalogAndSchema;
import liquibase.change.Change;
import liquibase.database.Database;
import liquibase.database.core.OracleDatabase;
import liquibase.diff.IndexTarget;
import liquibase.diff.compare.CompareControl;
import liquibase.diff.output.DiffOutputControl;
import liquibase.diff.output.changelog.AbstractChangeGenerator;
import liquibase.structure.core.Index;
import liquibase.structure.core.Schema;

/** Schema handling shared by indexes and the constraints that replace their backing indexes. */
abstract class AbstractIndexChangeGenerator extends AbstractChangeGenerator {

    protected Index handleBackingIndex(Index backing, Schema constraint, Schema createSchema,
                                       DiffOutputControl control, Database referenceDatabase, Database comparisonDatabase) {
        if (backing == null) {
            return null;
        }
        boolean targetKeys = IndexTarget.usesTargetKeys(control.getSchemaComparisons(), referenceDatabase, comparisonDatabase);
        if (!targetKeys && !(comparisonDatabase instanceof OracleDatabase)) {
            control.setAlreadyHandledChangedBackingIndex(backing);
            return backing;
        }
        Schema schema = backing.getSchema();
        boolean sameSchema = constraint != null && schema != null
                && constraint.toCatalogAndSchema().equals(schema.toCatalogAndSchema(), referenceDatabase);
        Schema target = sameSchema ? createSchema : getCreateSchema(schema, null, control, referenceDatabase, comparisonDatabase);
        if (targetKeys && target != null && !comparisonDatabase.supports(Schema.class)) {
            target = IndexTarget.resolve(target.toCatalogAndSchema(), comparisonDatabase);
        }
        Index targetIndex = target == schema ? backing : IndexTarget.inSchema(backing, target);
        // Mark only the key that the diff will visit. The source may itself be another target.
        control.setAlreadyHandledChangedBackingIndex(targetKeys ? targetIndex : backing);
        return targetIndex;
    }

    protected Schema getCreateSchema(Schema reference, Schema comparison, DiffOutputControl control,
                                     Database referenceDatabase, Database comparisonDatabase) {
        CompareControl.SchemaComparison[] mappings = control.getSchemaComparisons();
        if (mappings == null || mappings.length == 0 || reference == null) {
            return reference;
        }
        // A replacement belongs where the paired object was dropped. For missing objects and
        // legacy differences without a comparison object, follow the reference mapping only.
        if (comparison != null) {
            return comparison;
        }
        CatalogAndSchema source = reference.toCatalogAndSchema();
        Schema selected = null;
        for (CompareControl.SchemaComparison mapping : mappings) {
            if (mapping.getReferenceSchema().equals(source, referenceDatabase)) {
                // Keep the last match, as CompareControl.SchemaComparison.convertSchema does,
                // so an emitted index and its table resolve to the same target.
                selected = IndexTarget.resolve(mapping.getComparisonSchema(), comparisonDatabase);
            }
        }
        return selected == null ? reference : selected;
    }

    @Override
    public Change[] fixSchema(Change[] changes, CompareControl.SchemaComparison[] schemaComparisons) {
        // The generators resolve schemas while the source and target objects are still available.
        // A bidirectional rewrite here could reverse a mapping, including on delegated changes.
        return changes;
    }
}
