package liquibase.snapshot.jvm

import liquibase.CatalogAndSchema
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.snapshot.DatabaseSnapshot
import liquibase.snapshot.SnapshotControl
import liquibase.snapshot.SnapshotGeneratorFactory
import liquibase.structure.core.Column
import liquibase.structure.core.ForeignKey
import liquibase.structure.core.Index
import liquibase.structure.core.PrimaryKey
import liquibase.structure.core.Sequence
import liquibase.structure.core.ForeignKeyConstraintType
import liquibase.structure.core.UniqueConstraint
import liquibase.structure.core.Table
import liquibase.structure.core.View
import spock.lang.Specification

import java.sql.Connection
import java.sql.DriverManager
import java.sql.Statement

class SnapshotJvmBusinessRequirementsTest extends Specification {

    private Database database
    private String url

    def setup() {
        url = "jdbc:h2:mem:snapshot-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        database = DatabaseFactory.getInstance().openDatabase(url, "sa", "",
                null, null, null, null, new liquibase.resource.ClassLoaderResourceAccessor())
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE ACCOUNT (id INT PRIMARY KEY, name VARCHAR(50) NOT NULL, email VARCHAR(100) UNIQUE)")
            statement.execute("CREATE TABLE AUDIT (id INT, account_id INT, CONSTRAINT fk_audit_account FOREIGN KEY (account_id) REFERENCES ACCOUNT(id))")
            statement.execute("CREATE INDEX idx_account_name ON ACCOUNT(name)")
            statement.execute("CREATE VIEW ACTIVE_ACCOUNT AS SELECT id FROM ACCOUNT")
            statement.execute("CREATE SEQUENCE account_seq START WITH 10")
        }
    }

    def cleanup() {
        try { database?.close() } catch (Exception ignored) {}
    }

    def "snapshot captures tables, columns, keys, foreign keys, indexes, views and sequences"() {
        when:
        DatabaseSnapshot snapshot = SnapshotGeneratorFactory.getInstance()
                .createSnapshot(new CatalogAndSchema(null, "PUBLIC"), database, new SnapshotControl(database))

        then:
        snapshot.get(new Table(null, "PUBLIC", "ACCOUNT")) != null
        snapshot.get(new Column(Table.class, null, "PUBLIC", "ACCOUNT", "EMAIL")) != null
        snapshot.get(PrimaryKey.class).any { it.table?.name?.equalsIgnoreCase("ACCOUNT") }
        snapshot.get(ForeignKey.class).any { it.foreignKeyTable?.name?.equalsIgnoreCase("AUDIT") }
        snapshot.get(Index.class).any { it.name?.equalsIgnoreCase("IDX_ACCOUNT_NAME") }
        snapshot.get(View.class).any { it.name?.equalsIgnoreCase("ACTIVE_ACCOUNT") }
        snapshot.get(Sequence.class).any { it.name?.equalsIgnoreCase("ACCOUNT_SEQ") }
        snapshot.get(UniqueConstraint.class).any { it.table?.name?.equalsIgnoreCase("ACCOUNT") }
    }

    def "snapshot captures foreign-key rules, unique indexes and composite constraints"() {
        given:
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE PARENT (id INT PRIMARY KEY, code VARCHAR(20), region VARCHAR(20))")
            statement.execute("CREATE TABLE CHILD (id INT PRIMARY KEY, parent_id INT, " +
                    "CONSTRAINT fk_child_parent FOREIGN KEY (parent_id) REFERENCES PARENT(id) " +
                    "ON DELETE CASCADE ON UPDATE CASCADE)")
            statement.execute("CREATE INDEX idx_parent_code ON PARENT(code DESC)")
            statement.execute("CREATE UNIQUE INDEX uq_parent_code_region ON PARENT(code, region)")
            statement.execute("ALTER TABLE PARENT ADD CONSTRAINT uq_parent_pair UNIQUE (code, region)")
        }

        when:
        DatabaseSnapshot snapshot = SnapshotGeneratorFactory.getInstance()
                .createSnapshot(new CatalogAndSchema(null, "PUBLIC"), database, new SnapshotControl(database))
        def fk = snapshot.get(ForeignKey.class).find { it.foreignKeyTable?.name?.equalsIgnoreCase("CHILD") }
        def uniqueIndex = snapshot.get(Index.class).find { it.name?.equalsIgnoreCase("UQ_PARENT_CODE_REGION") }
        def composite = snapshot.get(UniqueConstraint.class).find { it.name?.equalsIgnoreCase("UQ_PARENT_PAIR") }

        then:
        fk != null
        fk.updateRule == ForeignKeyConstraintType.importedKeyCascade
        fk.deleteRule == ForeignKeyConstraintType.importedKeyCascade
        uniqueIndex != null
        uniqueIndex.isUnique()
        composite != null
        composite.columns.size() == 2
    }

    def "snapshot captures column types, defaults and auto-increment metadata"() {
        given:
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE SNAPSHOT_TYPES (" +
                    "id IDENTITY, " +
                    "name VARCHAR(20) DEFAULT 'new', " +
                    "amount DECIMAL(10,2), " +
                    "active BOOLEAN DEFAULT TRUE, " +
                    "payload BLOB, " +
                    "note CLOB)")
        }

        when:
        DatabaseSnapshot snapshot = SnapshotGeneratorFactory.getInstance()
                .createSnapshot(new CatalogAndSchema(null, "PUBLIC"), database, new SnapshotControl(database))
        def id = snapshot.get(new Column(Table.class, null, "PUBLIC", "SNAPSHOT_TYPES", "ID"))
        def name = snapshot.get(new Column(Table.class, null, "PUBLIC", "SNAPSHOT_TYPES", "NAME"))
        def amount = snapshot.get(new Column(Table.class, null, "PUBLIC", "SNAPSHOT_TYPES", "AMOUNT"))
        def active = snapshot.get(new Column(Table.class, null, "PUBLIC", "SNAPSHOT_TYPES", "ACTIVE"))
        def payload = snapshot.get(new Column(Table.class, null, "PUBLIC", "SNAPSHOT_TYPES", "PAYLOAD"))
        def note = snapshot.get(new Column(Table.class, null, "PUBLIC", "SNAPSHOT_TYPES", "NOTE"))

        then:
        id.autoIncrement
        name.defaultValue.toString().contains("new")
        amount.type.toString().toUpperCase().contains("DECIMAL")
        active.defaultValue.toString().toUpperCase().contains("TRUE")
        (payload.type.toString().toUpperCase().contains("BINARY") ||
                payload.type.toString().toUpperCase().contains("BLOB"))
        (note.type.toString().toUpperCase().contains("CHARACTER") ||
                note.type.toString().toUpperCase().contains("CLOB"))
    }
}
