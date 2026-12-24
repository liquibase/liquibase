package liquibase.diff.output.changelog.core

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.ResultSetMetaData
import java.sql.Statement
import liquibase.change.Change
import liquibase.change.core.AddAutoIncrementChange
import liquibase.change.core.AddColumnChange
import liquibase.change.core.AddDefaultValueChange
import liquibase.change.core.AddForeignKeyConstraintChange
import liquibase.change.core.AddNotNullConstraintChange
import liquibase.change.core.AddPrimaryKeyChange
import liquibase.change.core.AddUniqueConstraintChange
import liquibase.change.core.CreateIndexChange
import liquibase.change.core.CreateTableChange
import liquibase.change.core.DropColumnChange
import liquibase.change.core.DropDefaultValueChange
import liquibase.change.core.DropNotNullConstraintChange
import liquibase.change.core.DropTableChange
import liquibase.change.core.ModifyDataTypeChange
import liquibase.change.core.SetColumnRemarksChange
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.database.core.H2Database
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.MockDatabase
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.diff.DiffGeneratorFactory
import liquibase.diff.DiffResult
import liquibase.diff.ObjectDifferences
import liquibase.diff.compare.CompareControl
import liquibase.diff.output.DiffOutputControl
import liquibase.diff.output.changelog.ChangeGeneratorChain
import liquibase.diff.output.changelog.DiffToChangeLog
import liquibase.resource.ClassLoaderResourceAccessor
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.ForeignKey
import liquibase.structure.core.Index
import liquibase.structure.core.PrimaryKey
import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import liquibase.structure.core.UniqueConstraint
import liquibase.structure.core.View
import spock.lang.Specification
import spock.lang.Unroll

class MissingObjectChangeGeneratorBehaviorTest extends Specification {

    // ---- merged from MissingPrimaryKeyChangeGeneratorBugFixRegressionTest.groovy ----


    def "primary key without a table produces no change"() {
        given:
        def primaryKey = new PrimaryKey()
        primaryKey.setName("pk")

        expect:
        new MissingPrimaryKeyChangeGenerator().fixMissing(primaryKey, new DiffOutputControl(),
                new H2Database(), new H2Database(), null) == null
    }

    // ---- merged from MissingIndexChangeGeneratorBugFixRegressionTest.groovy ----


    def "missing index without a relation produces no change"() {
        given:
        def index = new Index("idx")

        when:
        def changes = new MissingIndexChangeGenerator().fixMissing(index, new DiffOutputControl(),
                new H2Database(), new H2Database(), null)

        then:
        changes.length == 0
    }

    // ---- merged from MissingTableChangeGeneratorBugFixRegressionTest.groovy ----


    def "table without a schema still generates a create-table change"() {
        given:
        def table = new Table().setName("t")
        def control = new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)

        when:
        def changes = new MissingTableChangeGenerator().fixMissing(table, control,
                new H2Database(), new H2Database(), null)

        then:
        changes.length == 1
        changes[0] instanceof CreateTableChange
        ((CreateTableChange) changes[0]).tableName == "t"
    }

    // ---- merged from MissingForeignKeyChangeGeneratorBugFixRegressionTest.groovy ----


    def "foreign key without a backing index is still generated"() {
        given:
        def parent = new Table("cat", "schema", "parent")
        def child = new Table("cat", "schema", "child")
        def fk = new ForeignKey("fk")
        fk.setPrimaryKeyTable(parent)
        fk.setForeignKeyTable(child)
        fk.setPrimaryKeyColumns([new Column("id")])
        fk.setForeignKeyColumns([new Column("parent_id")])

        when:
        def changes = new MissingForeignKeyChangeGenerator().fixMissing(fk, new DiffOutputControl(),
                new H2Database(), new H2Database(), null)

        then:
        changes.length == 1
        changes[0] instanceof AddForeignKeyConstraintChange
    }

    // ---- merged from DiffChangelogBugFixRegressionTest.groovy ----


    def "missing table handles null auto increment bounds"() {
        given:
        def table = new Table("cat", "schema", "table")
        def column = new Column()
        column.setName("id")
        column.setType(new DataType("int"))
        column.setAutoIncrementInformation(new Column.AutoIncrementInformation(null, null))
        table.addColumn(column)

        when:
        def control = new DiffOutputControl()
                .setIncludeCatalog(true)
                .setIncludeSchema(true)
                .setIncludeTablespace(true)
        def changes = new MissingTableChangeGenerator().fixMissing(
                table, control, new MockDatabase(), new MockDatabase(), new ChangeGeneratorChain(null))

        then:
        noExceptionThrown()
        changes.length == 1
        changes[0] instanceof CreateTableChange
    }

    // ---- merged from ChangedColumnChangeGeneratorBugFixRegressionTest.groovy ----


    def "boolean default value from a string is preserved"() {
        given:
        def table = new Table("catalog", "schema", "t")
        table.setSnapshotId("snapshot")
        def column = new Column("flag")
        column.setRelation(table)
        column.setType(new DataType("boolean"))
        def differences = new ObjectDifferences(new CompareControl())
        differences.addDifference("defaultValue", "true", "false")
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleDefaultValueDifferences(
                column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.size() == 1
        def change = (AddDefaultValueChange) changes[0]
        change.defaultValueBoolean == true
        !change.validate(new H2Database()).hasErrors()
    }

    def "numeric #number default on a boolean column maps to boolean #expected"() {
        given:
        def table = new Table("catalog", "schema", "t")
        def column = new Column("flag")
        column.setRelation(table)
        column.setType(new DataType("boolean"))
        def differences = new ObjectDifferences(new CompareControl())
        differences.addDifference("defaultValue", number, expected)
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleDefaultValueDifferences(
                column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.size() == 1
        def change = (AddDefaultValueChange) changes[0]
        change.defaultValueBoolean == expected
        !change.validate(new H2Database()).hasErrors()

        where:
        number | expected
        1      | true
        0      | false
    }

    def "numeric default other than 0 and 1 on a boolean column replays as a function"() {
        given:
        def table = new Table("catalog", "schema", "t")
        def column = new Column("flag")
        column.setRelation(table)
        column.setType(new DataType("boolean"))
        def differences = new ObjectDifferences(new CompareControl())
        differences.addDifference("defaultValue", 5, 5)
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleDefaultValueDifferences(
                column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.size() == 1
        def change = (AddDefaultValueChange) changes[0]
        change.defaultValueComputed?.toString() == "5"
        !change.validate(new H2Database()).hasErrors()
    }

    // ---- merged from MissingTableCoverageTest.groovy ----


    def "schema names are copied when requested"() {
        given:
        def table = new Table("cat", "schema", "t")
        def column = new Column("id")
        column.setType(new liquibase.structure.core.DataType("INT"))
        table.addColumn(column)
        def control = new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)

        when:
        def change = new MissingTableChangeGenerator().fixMissing(table, control,
                new H2Database(), new H2Database(), null)[0] as CreateTableChange

        then:
        change.tableName == "t"
        change.catalogName == "cat"
        change.schemaName == "schema"
        change.columns.size() == 1
    }

    def "remarks are propagated"() {
        given:
        def table = new Table("cat", "schema", "t")
        table.setRemarks("remarks")
        table.setTablespace("ts")
        def control = new DiffOutputControl()

        when:
        def change = new MissingTableChangeGenerator().fixMissing(table, control,
                new H2Database(), new H2Database(), null)[0] as CreateTableChange

        then:
        change.remarks == "remarks"
    }

    // ---- merged from MissingDataFilterCoverageTest.groovy ----


    private ResultSet resultSet() {
        def metadata = Mock(ResultSetMetaData) {
            getColumnCount() >> 3
            getColumnName(1) >> "id"
            getColumnName(2) >> "name"
            getColumnName(3) >> "other"
        }
        return Mock(ResultSet) { getMetaData() >> metadata }
    }

    private static Object invoke(String name, Class[] types, Object... args) {
        def method = MissingDataChangeGenerator.getDeclaredMethod(name, types)
        method.setAccessible(true)
        return method.invoke(new MissingDataChangeGenerator(), args)
    }

    def "no filters returns every column"() {
        expect:
        invoke("identifyColumnNames", [ResultSet, String, String, boolean] as Class[],
                resultSet(), null, null, true) == ["id", "name", "other"]
    }

    @Unroll
    def "include filter '#filter' returns matching columns"() {
        expect:
        invoke("identifyColumnNames", [ResultSet, String, String, boolean] as Class[],
                resultSet(), null, filter, true) == expected

        where:
        filter           | expected
        "column:id"      | ["id"]
        "column:id|name" | ["id", "name"]
    }

    def "exclude filter returns the remaining columns"() {
        expect:
        invoke("identifyColumnNames", [ResultSet, String, String, boolean] as Class[],
                resultSet(), "column:id", null, true) == ["name", "other"]
    }

    def "extractColumnInfo handles column selectors"() {
        expect:
        invoke("extractColumnInfo", [String] as Class[], "column:id,name") == "id"
        invoke("extractColumnInfo", [String] as Class[], "other") == "other"
    }

    // ---- merged from MissingForeignKeyCoverageTest.groovy ----


    private ForeignKey foreignKey() {
        def parent = new Table("cat", "schema", "parent")
        def child = new Table("cat", "schema", "child")
        def fk = new ForeignKey("fk")
        fk.setPrimaryKeyTable(parent)
        fk.setForeignKeyTable(child)
        fk.setPrimaryKeyColumns([new Column("id")])
        fk.setForeignKeyColumns([new Column("parent_id")])
        return fk
    }

    def "catalog and schema are propagated when requested"() {
        given:
        def control = new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)

        when:
        def change = new MissingForeignKeyChangeGenerator().fixMissing(foreignKey(), control,
                new H2Database(), new H2Database(), null)[0] as AddForeignKeyConstraintChange

        then:
        change.referencedTableCatalogName == "cat"
        change.referencedTableSchemaName == "schema"
        change.baseTableCatalogName == "cat"
        change.baseTableSchemaName == "schema"
    }

    def "backing index is registered for mssql"() {
        given:
        def fk = foreignKey()
        def index = new Index("idx")
        index.setRelation(fk.getForeignKeyTable())
        fk.setBackingIndex(index)
        def control = new DiffOutputControl()

        when:
        new MissingForeignKeyChangeGenerator().fixMissing(fk, control,
                new H2Database(), new H2Database(), null)

        then:
        control.alreadyHandledMissing(index, new H2Database())
    }

    // ---- merged from MissingGeneratorCoverageTest.groovy ----


    def "missing index produces a create-index change"() {
        given:
        def table = new Table("cat", "schema", "t")
        def index = new Index("idx", "cat", "schema", "t", new Column("id"))
        index.setUnique(true)
        def control = new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)

        when:
        def changes = new MissingIndexChangeGenerator().fixMissing(index, control,
                new H2Database(), new H2Database(), null)

        then:
        changes.length == 1
        changes[0] instanceof CreateIndexChange
        ((CreateIndexChange) changes[0]).tableName == "t"
        ((CreateIndexChange) changes[0]).columns.size() == 1
    }

    def "missing unique constraint produces an add-constraint change"() {
        given:
        def table = new Table("cat", "schema", "t")
        def constraint = new UniqueConstraint()
        constraint.setName("uq")
        constraint.setRelation(table)
        table.getUniqueConstraints().add(constraint)
        def control = new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)

        when:
        def changes = new MissingUniqueConstraintChangeGenerator().fixMissing(constraint, control,
                new H2Database(), new H2Database(), null)

        then:
        changes.length == 1
        changes[0] instanceof AddUniqueConstraintChange
        ((AddUniqueConstraintChange) changes[0]).tableName == "t"
    }

    def "missing unique constraint without a relation produces no change"() {
        given:
        def constraint = new UniqueConstraint()
        constraint.setName("uq")

        expect:
        new MissingUniqueConstraintChangeGenerator().fixMissing(constraint, new DiffOutputControl(),
                new H2Database(), new H2Database(), null) == null
    }

    // ---- merged from DiffMissingBusinessRequirementsTest.groovy ----

    private void ddl(Database database, String sql) {
        def url = database.connection.URL
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute(sql)
        }
    }

    def "diff generates missing table, missing column and drop table changes"() {
        given: "the only feature that needs live h2 databases wires them locally"
        def accessor = new ClassLoaderResourceAccessor()
        def source = DatabaseFactory.getInstance().openDatabase(
                "jdbc:h2:mem:diff-source-${UUID.randomUUID()};DB_CLOSE_DELAY=-1", "sa", "",
                null, null, null, null, accessor)
        def target = DatabaseFactory.getInstance().openDatabase(
                "jdbc:h2:mem:diff-target-${UUID.randomUUID()};DB_CLOSE_DELAY=-1", "sa", "",
                null, null, null, null, accessor)
        ddl(source, "CREATE TABLE SHARED (id INT)")
        ddl(source, "CREATE TABLE SOURCE_ONLY (id INT, name VARCHAR(50))")
        ddl(target, "CREATE TABLE SHARED (id INT, name VARCHAR(50))")
        ddl(target, "CREATE TABLE TARGET_ONLY (id INT)")

        when:
        DiffResult diff = DiffGeneratorFactory.getInstance().compare(source, target, CompareControl.STANDARD)
        DiffToChangeLog generator = new DiffToChangeLog(diff, new DiffOutputControl())
        List<Change> changes = generator.generateChangeSets().collectMany { it.changes }

        then:
        changes.any { it instanceof CreateTableChange && it.tableName.equalsIgnoreCase("SOURCE_ONLY") }
        changes.any { it instanceof DropColumnChange && it.tableName.equalsIgnoreCase("SHARED") }
        changes.any { it instanceof DropTableChange && it.tableName.equalsIgnoreCase("TARGET_ONLY") }

        cleanup:
        try { source?.close() } catch (Exception ignored) {}
        try { target?.close() } catch (Exception ignored) {}
    }

    // ---- merged from MissingPrimaryKeyCoverageTest.groovy ----


    private PrimaryKey primaryKey() {
        def table = new Table("cat", "schema", "t")
        def pk = new PrimaryKey()
        pk.setName("pk")
        pk.setTable(table)
        pk.addColumn(0, new Column("id"))
        return pk
    }

    def "missing primary key produces an add-primary-key change"() {
        given:
        def control = new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)

        when:
        def changes = new MissingPrimaryKeyChangeGenerator().fixMissing(primaryKey(), control,
                new H2Database(), new H2Database(), null)

        then:
        changes.length == 1
        changes[0] instanceof AddPrimaryKeyChange
        ((AddPrimaryKeyChange) changes[0]).tableName == "t"
        ((AddPrimaryKeyChange) changes[0]).columnNames == "id"
    }

    def "mssql non-clustered backing index is propagated"() {
        given:
        def pk = primaryKey()
        def index = new Index("idx")
        index.setRelation(pk.getTable())
        index.setClustered(false)
        pk.setBackingIndex(index)

        when:
        def change = new MissingPrimaryKeyChangeGenerator().fixMissing(pk, new DiffOutputControl(),
                new MSSQLDatabase(), new H2Database(), null)[0] as AddPrimaryKeyChange

        then:
        change.clustered == Boolean.FALSE
    }

    def "postgres clustered backing index is propagated"() {
        given:
        def pk = primaryKey()
        def index = new Index("idx")
        index.setRelation(pk.getTable())
        index.setClustered(true)
        pk.setBackingIndex(index)

        when:
        def change = new MissingPrimaryKeyChangeGenerator().fixMissing(pk, new DiffOutputControl(),
                new PostgresDatabase(), new H2Database(), null)[0] as AddPrimaryKeyChange

        then:
        change.clustered == Boolean.TRUE
    }

    // ---- merged from ChangedColumnChangeGeneratorCoverageTest.groovy ----


    private Column column(String type = "varchar(10)") {
        def table = new Table("catalog", "schema", "t")
        table.setSnapshotId("snapshot")
        def column = new Column("col")
        column.setRelation(table)
        column.setType(new DataType(type))
        return column
    }

    private ObjectDifferences differences() {
        return new ObjectDifferences(new CompareControl())
    }

    @Unroll
    def "nullable #reference creates #expected"() {
        given:
        def column = column()
        def differences = differences().addDifference("nullable", reference, !reference)
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleNullableDifferences(column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.size() == 1
        expected.isInstance(changes[0])

        where:
        reference | expected
        true      | DropNotNullConstraintChange
        false     | AddNotNullConstraintChange
    }

    def "auto increment reference value creates an add-auto-increment change"() {
        given:
        def column = column("int")
        def differences = differences().addDifference("autoIncrementInformation", new Column.AutoIncrementInformation(), null)
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleAutoIncrementDifferences(column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.size() == 1
        changes[0] instanceof AddAutoIncrementChange
    }

    def "dropped auto increment produces no change"() {
        given:
        def column = column("int")
        def differences = differences().addDifference("autoIncrementInformation", null, new Column.AutoIncrementInformation())
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleAutoIncrementDifferences(column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.isEmpty()
    }

    def "type difference creates modify-data-type"() {
        given:
        def column = column("varchar(20)")
        def differences = differences().addDifference("type", new DataType("varchar(20)"), new DataType("varchar(10)"))
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleTypeDifferences(column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.size() == 1
        changes[0] instanceof ModifyDataTypeChange
    }

    def "oracle clob conversion expands into a multi-step change list"() {
        given:
        def column = column("varchar(20)")
        def differences = differences().addDifference("type", new DataType("clob"), new DataType("varchar(20)"))
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleTypeDifferences(column, differences, new DiffOutputControl(), changes, new OracleDatabase(), new OracleDatabase())

        then:
        changes.size() == 5
        changes.any { it instanceof liquibase.change.core.OutputChange }
        changes.any { it instanceof liquibase.change.core.AddColumnChange }
        changes.any { it instanceof liquibase.change.core.RawSQLChange }
    }

    @Unroll
    def "default #reference creates #expected"() {
        given:
        def column = column(type)
        def differences = differences().addDifference("defaultValue", reference, "other")
        def changes = []

        when:
        new ChangedColumnChangeGenerator().handleDefaultValueDifferences(column, differences, new DiffOutputControl(), changes, new MockDatabase(), new MockDatabase())

        then:
        changes.size() == 1
        expected.isInstance(changes[0])

        where:
        reference        | type      | expected
        null             | "varchar(10)" | DropDefaultValueChange
        "text"           | "varchar(10)" | AddDefaultValueChange
        42               | "int"         | AddDefaultValueChange
        new Date()       | "timestamp"   | AddDefaultValueChange
        true             | "boolean"     | AddDefaultValueChange
        "true"           | "boolean"     | AddDefaultValueChange
    }

    def "remarks difference creates set-column-remarks"() {
        given:
        def column = column()
        column.setRemarks("new remarks")
        def differences = differences().addDifference("remarks", "new remarks", "old remarks")

        when:
        def changes = new ChangedColumnChangeGenerator().fixChanged(column, differences, new DiffOutputControl(), new MockDatabase(), new MockDatabase(), null)

        then:
        changes.size() == 1
        changes[0] instanceof SetColumnRemarksChange
    }

    def "view columns and columns without a snapshot are skipped"() {
        given:
        def view = new View()
        def columnInView = column()
        columnInView.setRelation(view)
        def noSnapshotTable = new Table("catalog", "schema", "t")
        def noSnapshot = new Column("col")
        noSnapshot.setRelation(noSnapshotTable)
        noSnapshot.setType(new DataType("varchar(10)"))

        expect:
        new ChangedColumnChangeGenerator().fixChanged(columnInView, differences(), new DiffOutputControl(), new MockDatabase(), new MockDatabase(), null) == null
        new ChangedColumnChangeGenerator().fixChanged(noSnapshot, differences(), new DiffOutputControl(), new MockDatabase(), new MockDatabase(), null) == null
    }

    // ---- merged from MissingTableChangeGeneratorTest.groovy ----


    private static CreateTableChange generate(Table table, DiffOutputControl control, Database reference, Database comparison = reference) {
        def changes = new MissingTableChangeGenerator().fixMissing(
                table, control, reference, comparison, new ChangeGeneratorChain(null))
        return (CreateTableChange) changes[0]
    }

    private static Column column__2(String name, String type, Boolean nullable = true) {
        def column = new Column()
        column.setName(name)
        column.setType(new DataType(type))
        column.setNullable(nullable)
        return column
    }

    private static DiffOutputControl fullControl() {
        return new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)
    }

    def "basic table creates a table change with catalog, schema and columns"() {
        given:
        def table = new Table("cat", "schema", "table")
        table.addColumn(column__2("id", "int", false))

        when:
        def change = generate(table, fullControl(), new MockDatabase())

        then:
        change.tableName == "table"
        change.catalogName == "cat"
        change.schemaName == "schema"
        change.columns.size() == 1
        change.columns[0].name == "id"
        change.columns[0].type == "INT"
        change.columns[0].constraints.nullable == false
    }

    def "catalog and schema are omitted when the control disables them"() {
        given:
        def table = new Table("cat", "schema", "table")
        table.addColumn(column__2("id", "int"))

        when:
        def control = new DiffOutputControl().setIncludeCatalog(false).setIncludeSchema(false)
        def change = generate(table, control, new MockDatabase())

        then:
        change.catalogName == null
        change.schemaName == null
    }

    def "table remarks are copied"() {
        given:
        def table = new Table("cat", "schema", "table")
        table.addColumn(column__2("id", "int"))
        table.setRemarks("a table")

        expect:
        generate(table, fullControl(), new MockDatabase()).remarks == "a table"
    }

    def "tablespace is copied only when enabled and supported"() {
        given:
        def table = new Table("cat", "schema", "table")
        table.addColumn(column__2("id", "int"))
        table.setTablespace("ts")
        def database = new MockDatabase() {
            @Override
            boolean supportsTablespaces() {
                return true
            }
        }

        expect:
        generate(table, fullControl().setIncludeTablespace(true), database).tablespace == "ts"
        generate(table, fullControl().setIncludeTablespace(false), database).tablespace == null
    }

    def "oracle global temporary tables keep their table type"() {
        given:
        def table = new Table("cat", "schema", "table")
        table.addColumn(column__2("id", "int"))
        table.setAttribute("temporary", "GLOBAL")

        expect:
        generate(table, fullControl(), new OracleDatabase()).tableType == "GLOBAL TEMPORARY"
    }

    def "postgres partitioned tables keep partition by"() {
        given:
        def table = new Table("cat", "schema", "table")
        table.addColumn(column__2("id", "int"))
        table.setPartitionBy("RANGE (id)")

        expect:
        generate(table, fullControl(), new PostgresDatabase()).partitionBy == "RANGE (id)"
    }

    def "primary key in table order becomes a column constraint"() {
        given:
        def table = new Table("cat", "schema", "table")
        def first = column__2("id", "int", false)
        table.addColumn(first)
        def pk = new PrimaryKey("pk_table", "cat", "schema", "table", first)
        table.setPrimaryKey(pk)

        when:
        def change = generate(table, fullControl(), new MockDatabase())

        then:
        change.columns[0].constraints.primaryKey
        change.columns[0].constraints.primaryKeyName == "pk_table"
    }

    def "primary key in a different order is emitted separately"() {
        given:
        def table = new Table("cat", "schema", "table")
        def a = column__2("a", "int", false)
        def b = column__2("b", "int", false)
        table.addColumn(a)
        table.addColumn(b)
        def pk = new PrimaryKey("pk_table", "cat", "schema", "table", b, a)
        table.setPrimaryKey(pk)

        when:
        def change = generate(table, fullControl(), new MockDatabase())

        then:
        change.columns.every { it.constraints == null || !it.constraints.primaryKey }
    }

    def "mysql primary key named PRIMARY drops the invalid constraint name"() {
        given:
        def table = new Table("cat", "schema", "table")
        def id = column__2("id", "int", false)
        table.addColumn(id)
        table.setPrimaryKey(new PrimaryKey("PRIMARY", "cat", "schema", "table", id))

        when:
        def change = generate(table, fullControl(), new MySQLDatabase())

        then:
        change.columns[0].constraints.primaryKey
        change.columns[0].constraints.primaryKeyName == null
    }

    def "single-column unique constraints on mysql become column constraints"() {
        given:
        def table = new Table("cat", "schema", "table")
        def email = column__2("email", "varchar(100)")
        table.addColumn(email)
        table.getUniqueConstraints().add(new UniqueConstraint("uq_email", "cat", "schema", "table", email))

        when:
        def change = generate(table, fullControl(), new MySQLDatabase())

        then:
        change.columns[0].constraints.unique
    }

    @Unroll
    def "default value of type #kind is copied"() {
        given:
        def table = new Table("cat", "schema", "table")
        def column = column__2("value", type)
        column.setDefaultValue(value)
        table.addColumn(column)

        when:
        def change = generate(table, fullControl(), new MockDatabase())

        then:
        change.columns[0]."${field}" == expected

        where:
        kind        | type        | value                                                    | field                  | expected
        "string"    | "varchar"   | "abc"                                                    | "defaultValue"         | "abc"
        "number"    | "int"       | 42                                                       | "defaultValueNumeric"  | 42
        "boolean"   | "boolean"   | true                                                     | "defaultValueBoolean"  | true
        "date"      | "date"      | new java.util.Date(0)                                    | "defaultValueDate"     | new java.util.Date(0)
        "function"  | "varchar"   | new liquibase.statement.DatabaseFunction("NOW()")        | "defaultValueComputed" | new liquibase.statement.DatabaseFunction("NOW()")
    }

    @Unroll
    def "nullable #nullable column gets the expected constraint"() {
        given:
        def table = new Table("cat", "schema", "table")
        table.addColumn(column__2("id", "int", nullable))

        when:
        def change = generate(table, fullControl(), new MockDatabase())

        then:
        (change.columns[0].constraints?.nullable == false) == expected

        where:
        nullable | expected
        false    | true
        true     | false
    }

    def "fixMissing propagates partitionBy from postgres reference table"() {
        given:
        def table = new Table(null, "public", "test_tbl_part")
        table.addColumn(new Column("test_date_int").setType(new DataType("int")))
        table.setPartitionBy("RANGE (test_date_int)")

        when:
        def changes = new MissingTableChangeGenerator().fixMissing(
                table, new DiffOutputControl(), new PostgresDatabase(), new PostgresDatabase(),
                new ChangeGeneratorChain(null))

        then:
        changes.length == 1
        ((CreateTableChange) changes[0]).getPartitionBy() == "RANGE (test_date_int)"
    }

    def "fixMissing leaves partitionBy null when reference table has no partition spec"() {
        given:
        def table = new Table(null, "public", "plain_tbl")
        table.addColumn(new Column("id").setType(new DataType("int")))

        when:
        def changes = new MissingTableChangeGenerator().fixMissing(
                table, new DiffOutputControl(), new PostgresDatabase(), new PostgresDatabase(),
                new ChangeGeneratorChain(null))

        then:
        ((CreateTableChange) changes[0]).getPartitionBy() == null
    }

    def "fixMissing handles a table whose unique constraint collection is absent"() {
        given:
        def table = new Table(null, "public", "no_uq_tbl")
        table.addColumn(new Column("id").setType(new DataType("int")))
        table.setAttribute("uniqueConstraints", null)

        when:
        def changes = new MissingTableChangeGenerator().fixMissing(
                table, new DiffOutputControl(), new PostgresDatabase(), new PostgresDatabase(),
                new ChangeGeneratorChain(null))

        then:
        table.getUniqueConstraints() == null
        changes.length == 1
        ((CreateTableChange) changes[0]).getTableName() == "no_uq_tbl"
    }
}
