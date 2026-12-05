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
}
