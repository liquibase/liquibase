package liquibase.diff.output.changelog

import liquibase.change.core.CreateIndexChange
import liquibase.diff.compare.CompareControl
import liquibase.diff.output.changelog.core.ChangedIndexChangeGenerator
import liquibase.CatalogAndSchema
import spock.lang.Specification

class ChangeGeneratorCoverageTest extends Specification {

    def "fixSchema converts the comparison schema to the reference schema"() {
        given:
        def generator = new ChangedIndexChangeGenerator()
        def change = new CreateIndexChange()
        change.setSchemaName("cmp_schema")
        def comparisons = [new CompareControl.SchemaComparison(
                new CatalogAndSchema("ref_catalog", "ref_schema"),
                new CatalogAndSchema("cmp_catalog", "cmp_schema"))] as CompareControl.SchemaComparison[]

        when:
        def result = generator.fixSchema([change] as liquibase.change.Change[], comparisons)

        then:
        result == [change] as liquibase.change.Change[]
        change.schemaName == "ref_schema"
    }

    def "fixSchema leaves an unmatched schema untouched"() {
        given:
        def generator = new ChangedIndexChangeGenerator()
        def change = new CreateIndexChange()
        change.setSchemaName("other_schema")
        def comparisons = [new CompareControl.SchemaComparison(
                new CatalogAndSchema("ref_catalog", "ref_schema"),
                new CatalogAndSchema("cmp_catalog", "cmp_schema"))] as CompareControl.SchemaComparison[]

        when:
        generator.fixSchema([change] as liquibase.change.Change[], comparisons)

        then:
        change.schemaName == "other_schema"
    }

    def "fixSchema tolerates a null change array"() {
        expect:
        new ChangedIndexChangeGenerator().fixSchema(null, new CompareControl.SchemaComparison[0]) == null
    }
}
