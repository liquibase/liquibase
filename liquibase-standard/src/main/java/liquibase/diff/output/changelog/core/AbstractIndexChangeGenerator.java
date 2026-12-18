package liquibase.diff.output.changelog.core;

import liquibase.CatalogAndSchema;
import liquibase.change.Change;
import liquibase.database.Database;
import liquibase.diff.compare.CompareControl;
import liquibase.diff.output.DiffOutputControl;
import liquibase.diff.output.changelog.AbstractChangeGenerator;
import liquibase.structure.core.Schema;

/** Schema handling shared by indexes and the constraints that replace their backing indexes. */
abstract class AbstractIndexChangeGenerator extends AbstractChangeGenerator {

    protected Schema getCreateSchema(Schema reference, Schema comparison, DiffOutputControl control, Database referenceDatabase) {
        CompareControl.SchemaComparison[] mappings = control.getSchemaComparisons();
        if (mappings == null || mappings.length == 0 || reference == null) {
            return reference;
        }
        // A replacement belongs where the paired object was dropped. For missing objects and
        // legacy differences without a comparison object, follow the reference mapping only.
        if (comparison != null) {
            return comparison;
        }
        for (CompareControl.SchemaComparison mapping : mappings) {
            if (mapping.getReferenceSchema().equals(reference.toCatalogAndSchema(), referenceDatabase)) {
                CatalogAndSchema target = mapping.getComparisonSchema();
                return new Schema(target.getCatalogName(), target.getSchemaName());
            }
        }
        return reference;
    }

    @Override
    public Change[] fixSchema(Change[] changes, CompareControl.SchemaComparison[] schemaComparisons) {
        // The generators resolve schemas while the source and target objects are still available.
        // A bidirectional rewrite here could reverse a mapping, including on delegated changes.
        return changes;
    }
}
