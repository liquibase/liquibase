package liquibase.diff.output.changelog.core

import liquibase.change.core.CreateTableChange
import liquibase.database.Database
import liquibase.database.core.MockDatabase
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.diff.output.DiffOutputControl
import liquibase.diff.output.changelog.ChangeGeneratorChain
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.PrimaryKey
import liquibase.structure.core.Table
import liquibase.structure.core.UniqueConstraint
import spock.lang.Specification
import spock.lang.Unroll

class MissingTableChangeGeneratorTest extends Specification {

    private static CreateTableChange generate(Table table, DiffOutputControl control, Database reference, Database comparison = reference) {
        def changes = new MissingTableChangeGenerator().fixMissing(
                table, control, reference, comparison, new ChangeGeneratorChain(null))
        return (CreateTableChange) changes[0]
    }

    private static Column column(String name, String type, Boolean nullable = true) {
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
        table.addColumn(column("id", "int", false))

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
        table.addColumn(column("id", "int"))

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
        table.addColumn(column("id", "int"))
        table.setRemarks("a table")

        expect:
        generate(table, fullControl(), new MockDatabase()).remarks == "a table"
    }

    def "tablespace is copied only when enabled and supported"() {
        given:
        def table = new Table("cat", "schema", "table")
        table.addColumn(column("id", "int"))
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
        table.addColumn(column("id", "int"))
        table.setAttribute("temporary", "GLOBAL")

        expect:
        generate(table, fullControl(), new OracleDatabase()).tableType == "GLOBAL TEMPORARY"
    }

    def "postgres partitioned tables keep partition by"() {
        given:
        def table = new Table("cat", "schema", "table")
        table.addColumn(column("id", "int"))
        table.setPartitionBy("RANGE (id)")

        expect:
        generate(table, fullControl(), new PostgresDatabase()).partitionBy == "RANGE (id)"
    }

    def "primary key in table order becomes a column constraint"() {
        given:
        def table = new Table("cat", "schema", "table")
        def first = column("id", "int", false)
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
        def a = column("a", "int", false)
        def b = column("b", "int", false)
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
        def id = column("id", "int", false)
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
        def email = column("email", "varchar(100)")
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
        def column = column("value", type)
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
        table.addColumn(column("id", "int", nullable))

        when:
        def change = generate(table, fullControl(), new MockDatabase())

        then:
        (change.columns[0].constraints?.nullable == false) == expected

        where:
        nullable | expected
        false    | true
        true     | false
    }
}
