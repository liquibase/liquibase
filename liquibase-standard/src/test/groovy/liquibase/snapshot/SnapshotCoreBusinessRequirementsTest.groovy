package liquibase.snapshot

import liquibase.CatalogAndSchema
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.resource.ClassLoaderResourceAccessor
import liquibase.structure.core.Column
import liquibase.structure.core.Schema
import liquibase.structure.core.Sequence
import liquibase.structure.core.Table
import liquibase.structure.core.View
import spock.lang.Specification

import java.sql.Connection
import java.sql.DriverManager
import java.sql.Statement

class SnapshotCoreBusinessRequirementsTest extends Specification {

    private Database database
    private String url

    def setup() {
        url = "jdbc:h2:mem:snapshot-core-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        database = DatabaseFactory.getInstance().openDatabase(url, "sa", "",
                null, null, null, null, new ClassLoaderResourceAccessor())
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE SNAPSHOT_ACCOUNT (id INT PRIMARY KEY, name VARCHAR(50) NOT NULL)")
            statement.execute("CREATE VIEW SNAPSHOT_ACTIVE AS SELECT id FROM SNAPSHOT_ACCOUNT")
            statement.execute("CREATE SEQUENCE snapshot_seq START WITH 5")
        }
    }

    def cleanup() {
        try { database?.close() } catch (Exception ignored) {}
    }

    def "snapshot control includes requested types and excludes others"() {
        given:
        def control = new SnapshotControl(database, Table.class, Column.class)

        expect:
        control.shouldInclude(Table.class)
        control.shouldInclude(Column.class)
        !control.shouldInclude(Sequence.class)
        control.typesToInclude.contains(Table.class)
        control.typesToInclude.contains(Column.class)
    }

    def "snapshot core captures schema objects and referenced objects"() {
        when:
        def control = new SnapshotControl(database)
        DatabaseSnapshot snapshot = SnapshotGeneratorFactory.getInstance()
                .createSnapshot(new CatalogAndSchema(null, "PUBLIC"), database, control)

        then:
        snapshot.get(new Table(null, "PUBLIC", "SNAPSHOT_ACCOUNT")) != null
        snapshot.get(new Column(Table.class, null, "PUBLIC", "SNAPSHOT_ACCOUNT", "NAME")) != null
        snapshot.get(View.class).any { it.name?.equalsIgnoreCase("SNAPSHOT_ACTIVE") }
        snapshot.get(Sequence.class).any { it.name?.equalsIgnoreCase("SNAPSHOT_SEQ") }
        snapshot.referencedObjects != null
        snapshot.get(Schema.class)*.name.contains("PUBLIC")
    }

    def "bulk-fetched rows stay partitioned by schema under the turkish locale"() {
        given: "schemas INV and OTHER; the tr locale lowercases INV to a dotless i"
        def original = Locale.default
        Locale.setDefault(new Locale("tr"))
        def oracle = new liquibase.database.core.OracleDatabase()
        def extractor = new ResultSetCache.ResultSetExtractor(oracle) {
            @Override
            boolean bulkContainsSchema(String schemaKey) { true }

            @Override
            String getSchemaKey(CachedRow row) { row.getString("TABLE_SCHEM") }

            @Override
            protected boolean shouldBulkSelect(String schemaKey, ResultSetCache resultSetCache) { true }

            @Override
            ResultSetCache.RowData rowKeyParameters(CachedRow row) {
                new ResultSetCache.RowData(null, row.getString("TABLE_SCHEM"), oracle, row.getString("TABLE_NAME"))
            }

            @Override
            ResultSetCache.RowData wantedKeyParameters() {
                new ResultSetCache.RowData(null, "INV", oracle, "T")
            }

            @Override
            List<CachedRow> fastFetch() { [] }

            @Override
            List<CachedRow> bulkFetch() {
                [new CachedRow([TABLE_SCHEM: "INV", TABLE_NAME: "T", MARK: "inv"]),
                 new CachedRow([TABLE_SCHEM: "OTHER", TABLE_NAME: "T", MARK: "other"])]
            }
        }

        when:
        def rows = new ResultSetCache().get(extractor)

        then: "only the rows of the requested schema are returned"
        rows*.getString("MARK") == ["inv"]

        cleanup:
        Locale.setDefault(original)
    }
}
