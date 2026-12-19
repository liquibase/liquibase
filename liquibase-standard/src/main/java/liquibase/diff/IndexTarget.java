package liquibase.diff;

import liquibase.CatalogAndSchema;
import liquibase.database.Database;
import liquibase.diff.compare.CompareControl;
import liquibase.structure.core.Index;
import liquibase.structure.core.Relation;
import liquibase.structure.core.Schema;
import liquibase.structure.core.Table;
import liquibase.structure.core.View;

/** Keeps an index's selected comparison namespace through diff and changelog generation. */
public final class IndexTarget {
    private static final String TARGET_SCHEMA = "diffTargetSchema";

    private IndexTarget() {
    }

    public static Schema getSchema(Index index) {
        return index.getAttribute(TARGET_SCHEMA, Schema.class);
    }

    /** The diff result and constraint generators must use the same keys for backing indexes. */
    public static boolean usesTargetKeys(CompareControl.SchemaComparison[] mappings,
                                         Database referenceDatabase, Database comparisonDatabase) {
        if (mappings == null) {
            return false;
        }
        for (int i = 0; i < mappings.length; i++) {
            for (int j = 0; j < i; j++) {
                if (mappings[i].getReferenceSchema().equals(mappings[j].getReferenceSchema(), referenceDatabase)
                        && !mappings[i].getComparisonSchema().equals(mappings[j].getComparisonSchema(), comparisonDatabase)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Resolves a reference namespace forward through the schema mappings. The last matching
     * mapping wins, so every generator that has no paired comparison object picks the same target.
     */
    public static Schema resolveReference(Schema reference, CompareControl.SchemaComparison[] mappings,
                                          Database referenceDatabase, Database comparisonDatabase) {
        if (mappings == null || mappings.length == 0 || reference == null) {
            return reference;
        }
        CatalogAndSchema source = reference.toCatalogAndSchema();
        Schema selected = null;
        for (CompareControl.SchemaComparison mapping : mappings) {
            if (mapping.getReferenceSchema().equals(source, referenceDatabase)) {
                selected = resolve(mapping.getComparisonSchema(), comparisonDatabase);
            }
        }
        return selected == null ? reference : selected;
    }

    public static Schema resolve(CatalogAndSchema target, Database database) {
        // Preserve explicit spelling, resolving only omitted qualifiers against the target.
        String catalog = target.getCatalogName();
        String schema = target.getSchemaName();
        if (!database.supports(Schema.class)) {
            String name = catalog != null ? catalog : schema;
            if (name == null) {
                name = database.getDefaultCatalogName();
            }
            return new Schema(name, name);
        }
        return new Schema(catalog != null ? catalog : database.getDefaultCatalogName(),
                schema != null ? schema : database.getDefaultSchemaName());
    }

    public static Index inSchema(Index reference, Schema target) {
        Relation source = reference.getRelation();
        if (source == null || target == null) {
            return reference;
        }
        // DiffResult keys and changelog ordering both use the relation's schema. Give each
        // target its own key without reparenting the snapshot's table or its columns.
        Relation relation = source instanceof View ? new View() : new Table();
        for (String attribute : source.getAttributes()) {
            relation.setAttribute(attribute, source.getAttribute(attribute, Object.class));
        }
        relation.setName(source.getName()).setSchema(target);
        Index result = new Index().setRelation(relation);
        for (String attribute : reference.getAttributes()) {
            if (!"table".equals(attribute)) {
                result.setAttribute(attribute, reference.getAttribute(attribute, Object.class));
            }
        }
        result.setAttribute(TARGET_SCHEMA, target);
        return result;
    }
}
