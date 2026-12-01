package liquibase.snapshot

import liquibase.CatalogAndSchema
import liquibase.database.Database
import liquibase.exception.DatabaseException
import spock.lang.Specification
import spock.lang.Unroll

import java.sql.SQLException

class ResultSetCacheCoverageTest extends Specification {

    private Database database(boolean catalog, boolean schema, boolean caseSensitive) {
        return Mock(Database) {
            supports(_) >> { Class type -> (type == liquibase.structure.core.Catalog && catalog) || (type == liquibase.structure.core.Schema && schema) }
            getSchemaAndCatalogCase() >> CatalogAndSchema.CatalogAndSchemaCase.LOWER_CASE
            isCaseSensitive() >> caseSensitive
        }
    }

    def "row data produces schema keys for catalog/schema combinations"() {
        given:
        def both = database(true, true, false)
        def schemaOnly = database(false, true, false)
        def none = database(false, false, false)

        expect:
        new TestRowData("CAT", "SCHEMA", both, "KEY").createSchemaKey(both) == "cat.schema"
        new TestRowData(null, "SCHEMA", schemaOnly, "KEY").createSchemaKey(schemaOnly) == "schema"
        new TestRowData("CAT", null, schemaOnly, "KEY").createSchemaKey(schemaOnly) == "cat"
        new TestRowData(null, null, none, "KEY").createSchemaKey(none) == "all"
    }

    def "row data permutations include null variants"() {
        given:
        def database = database(true, true, false)
        def rowData = new TestRowData("CAT", "SCHEMA", database, "A", "B")

        expect:
        rowData.keyPermutations.toList() as Set == ["a:b", "a:null", "null:b", "null:null"] as Set
    }

    @Unroll
    def "row data keys honor case sensitivity #caseSensitive"() {
        given:
        def database = database(true, true, caseSensitive)
        def rowData = new TestRowData("CAT", "SCHEMA", database, "MixedCase")

        expect:
        rowData.createParamsKey(database) == expected

        where:
        caseSensitive | expected
        true          | "MixedCase"
        false         | "mixedcase"
    }

    def "cache stores and returns fetched rows by key"() {
        given:
        def database = database(true, true, false)
        def cache = new ResultSetCache()
        def extractor = new TestExtractor(database)

        when:
        def first = cache.get(extractor)
        def second = cache.get(extractor)

        then:
        first.size() == 1
        second.size() == 1
        first[0].get("COL") == "v"
    }

    def "cache info round-trips values"() {
        given:
        def cache = new ResultSetCache()

        when:
        cache.putInfo("key", "value")

        then:
        cache.getInfo("key", String.class) == "value"
        cache.getInfo("missing", String.class) == null
    }
}

class TestRowData extends ResultSetCache.RowData {
    TestRowData(String catalog, String schema, Database database, String... parameters) {
        super(catalog, schema, database, parameters)
    }
}

class TestExtractor extends ResultSetCache.ResultSetExtractor {
    private final Database db

    TestExtractor(Database db) {
        super(db)
        this.db = db
    }

    @Override
    boolean bulkContainsSchema(String schemaKey) { return false }

    @Override
    ResultSetCache.RowData rowKeyParameters(CachedRow row) {
        return new TestRowData("CAT", "SCHEMA", db, "KEY")
    }

    @Override
    ResultSetCache.RowData wantedKeyParameters() {
        return new TestRowData("CAT", "SCHEMA", db, "KEY")
    }

    @Override
    List<CachedRow> fastFetch() throws SQLException, DatabaseException {
        return [new CachedRow(["COL": "v"])]
    }

    @Override
    List<CachedRow> bulkFetch() throws SQLException, DatabaseException {
        return [new CachedRow(["COL": "v"])]
    }
}
