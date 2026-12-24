package liquibase.snapshot.jvm

import java.sql.Connection
import java.sql.DriverManager
import java.sql.Statement
import liquibase.CatalogAndSchema
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.database.core.H2Database
import liquibase.database.core.InformixDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.snapshot.CachedRow
import liquibase.snapshot.DatabaseSnapshot
import liquibase.snapshot.SnapshotControl
import liquibase.snapshot.SnapshotGeneratorFactory
import liquibase.structure.core.Column
import liquibase.structure.core.ForeignKey
import liquibase.structure.core.ForeignKeyConstraintType
import liquibase.structure.core.Index
import liquibase.structure.core.PrimaryKey
import liquibase.structure.core.Sequence
import liquibase.structure.core.Table
import liquibase.structure.core.UniqueConstraint
import liquibase.structure.core.View
import spock.lang.Specification
import spock.lang.Unroll

class TableAndJdbcSnapshotBehaviorTest extends Specification {

    // ---- merged from JdbcSnapshotGeneratorBugFixRegressionTest.groovy ----


    def "postgres quoted identifiers are unescaped, not stripped"() {
        given:
        def generator = new ColumnSnapshotGenerator()

        expect:
        generator.cleanNameFromDatabase('"a""b"', new PostgresDatabase()) == 'a"b'
        generator.cleanNameFromDatabase('"plain"', new PostgresDatabase()) == "plain"
        generator.cleanNameFromDatabase("plain", new PostgresDatabase()) == "plain"
    }

    // ---- merged from TableSnapshotGeneratorBugFixRegressionTest.groovy ----


    def "lowercase temporary table metadata is recognized"() {
        given:
        def row = new CachedRow([
                TABLE_NAME: "t",
                TABLE_CAT: "cat",
                TABLE_SCHEM: "schema",
                REMARKS: null,
                TABLESPACE_NAME: null,
                DEFAULT_TABLESPACE: null,
                TEMPORARY: "y",
                DURATION: "sys\$session"
        ])

        when:
        def table = new TableSnapshotGenerator().readTable(row, new H2Database())

        then:
        table.getAttribute("temporary", String.class) == "GLOBAL"
        table.getAttribute("duration", String.class) == "ON COMMIT PRESERVE ROWS"
    }

    // ---- merged from JdbcSnapshotNameCoverageTest.groovy ----


    def generator = new ColumnSnapshotGenerator()

    @Unroll
    def "clean name handles #label"() {
        expect:
        generator.cleanNameFromDatabase(input, database) == expected

        where:
        label                    | database            | input       | expected
        "null"                   | new H2Database()    | null        | null
        "whitespace"             | new H2Database()    | "  name  "  | "name"
        "informix keeps spaces"  | new InformixDatabase() | " name " | " name "
        "postgres quoted"        | new PostgresDatabase() | '"name"' | "name"
        "postgres escaped quote" | new PostgresDatabase() | '"a""b"' | 'a"b'
        "postgres unquoted"      | new PostgresDatabase() | "name"   | "name"
        "postgres expression keeps quotes" | new PostgresDatabase() | 'lower("First")' | 'lower("First")'
        "h2 plain"               | new H2Database()    | "name"      | "name"
    }

    // ---- merged from TableSnapshotReadCoverageTest.groovy ----


    private CachedRow row(Map overrides = [:]) {
        def values = [
                TABLE_NAME: "t",
                TABLE_CAT: "cat",
                TABLE_SCHEM: "schema",
                REMARKS: null,
                TABLESPACE_NAME: null,
                DEFAULT_TABLESPACE: null,
                TEMPORARY: null,
                DURATION: null,
                PARTITION_BY: null
        ]
        values.putAll(overrides)
        return new CachedRow(values)
    }

    def "remarks escapes are normalized"() {
        when:
        def table = new TableSnapshotGenerator().readTable(row(REMARKS: "it''s"), new H2Database())

        then:
        table.remarks == "it's"
    }

    def "default tablespace flag is parsed from metadata"() {
        when:
        def table = new TableSnapshotGenerator().readTable(row(DEFAULT_TABLESPACE: "true"), new H2Database())

        then:
        table.isDefaultTablespace()
    }

    @Unroll
    def "temporary #temporary with #duration gets #attribute=#value"() {
        given:
        def table = new TableSnapshotGenerator().readTable(row(TEMPORARY: temporary, DURATION: duration), new H2Database())

        expect:
        table.getAttribute(attribute, String.class) == value

        where:
        temporary | duration          | attribute   | value
        "Y"       | "SYS\$TRANSACTION" | "duration"  | "ON COMMIT DELETE ROWS"
        "y"       | "sys\$transaction" | "duration"  | "ON COMMIT DELETE ROWS"
        "Y"       | "SYS\$SESSION"     | "duration"  | "ON COMMIT PRESERVE ROWS"
        "N"       | null               | "duration"  | null
    }

    def "postgres partition metadata is preserved"() {
        when:
        def table = new TableSnapshotGenerator().readTable(row(PARTITION_BY: "RANGE (created_at)"), new PostgresDatabase())

        then:
        table.partitionBy == "RANGE (created_at)"
    }

    // ---- merged from SnapshotJvmBusinessRequirementsTest.groovy ----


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
        (payload.type.typeName.toUpperCase() in ["BLOB", "BINARY LARGE OBJECT"])
        (note.type.typeName.toUpperCase() in ["CLOB", "CHARACTER LARGE OBJECT"])
    }
}
