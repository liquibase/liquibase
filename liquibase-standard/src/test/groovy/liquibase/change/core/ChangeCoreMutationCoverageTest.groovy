package liquibase.change.core

import liquibase.change.Change
import liquibase.change.AddColumnConfig
import liquibase.change.ColumnConfig
import liquibase.change.ConstraintsConfig
import liquibase.database.core.MockDatabase
import liquibase.statement.ForeignKeyConstraint
import liquibase.statement.core.AddColumnStatement
import liquibase.statement.core.DropColumnStatement
import liquibase.statement.core.DropTableStatement
import spock.lang.Specification
import spock.lang.Unroll

class ChangeCoreMutationCoverageTest extends Specification {

    @Unroll
    def "catalog/schema/table accessors round-trip for #change.class.simpleName"() {
        given:
        def values = [catalogName: "catalog", schemaName: "schema", tableName: "table"]
        def applied = []

        when:
        values.each { name, value ->
            if (change.metaClass.respondsTo(change, "set" + name.capitalize())) {
                change.invokeMethod("set" + name.capitalize(), [value] as Object[])
                applied << name
            }
        }

        then:
        applied.each { name ->
            assert change."${name}" == values[name]
        }

        where:
        change << [
                new AddAutoIncrementChange(), new AddColumnChange(), new AddDefaultValueChange(),
                new AddNotNullConstraintChange(), new AddPrimaryKeyChange(), new AddUniqueConstraintChange(),
                new CreateIndexChange(), new CreateTableChange(), new DeleteDataChange(),
                new DropColumnChange(), new DropIndexChange(), new DropNotNullConstraintChange(),
                new DropPrimaryKeyChange(), new DropTableChange(), new DropUniqueConstraintChange(),
                new DropViewChange(), new InsertDataChange(), new MergeColumnChange(),
                new ModifyDataTypeChange(), new RenameColumnChange(), new RenameTableChange(),
                new RenameViewChange(), new SetColumnRemarksChange(), new SetTableRemarksChange(),
                new UpdateDataChange()
        ]
    }

    def "add not null constraint inverse carries all identifying fields"() {
        given:
        def change = new AddNotNullConstraintChange()
        change.setCatalogName("catalog")
        change.setSchemaName("schema")
        change.setTableName("table")
        change.setColumnName("column")
        change.setColumnDataType("int")

        when:
        Change inverse = change.createInverses()[0]

        then:
        inverse instanceof DropNotNullConstraintChange
        inverse.schemaName == "schema"
        inverse.tableName == "table"
        inverse.columnName == "column"
        inverse.columnDataType == "int"
    }

    def "create table inverse drops the same table"() {
        given:
        def change = new CreateTableChange()
        change.setCatalogName("catalog")
        change.setSchemaName("schema")
        change.setTableName("table")

        when:
        Change inverse = change.createInverses()[0]

        then:
        inverse instanceof DropTableChange
        inverse.catalogName == "catalog"
        inverse.schemaName == "schema"
        inverse.tableName == "table"
    }

    def "create index inverse drops the same index"() {
        given:
        def change = new CreateIndexChange()
        change.setCatalogName("catalog")
        change.setSchemaName("schema")
        change.setTableName("table")
        change.setIndexName("idx")

        when:
        Change inverse = change.createInverses()[0]

        then:
        inverse instanceof DropIndexChange
        inverse.schemaName == "schema"
        inverse.tableName == "table"
        inverse.indexName == "idx"
    }

    def "add column inverse drops the same column"() {
        given:
        def change = new AddColumnChange()
        change.setCatalogName("catalog")
        change.setSchemaName("schema")
        change.setTableName("table")
        def column = new ColumnConfig()
        column.setName("column")
        column.setType("int")
        change.setColumns([column])

        when:
        Change inverse = change.createInverses()[0]

        then:
        inverse instanceof DropColumnChange
        inverse.catalogName == "catalog"
        inverse.schemaName == "schema"
        inverse.tableName == "table"
        inverse.columns*.name == ["column"]
    }

    def "add column with a foreign key keeps the referenced table catalog and schema"() {
        given:
        def change = new AddColumnChange()
        change.setCatalogName("catalog")
        change.setSchemaName("schema")
        change.setTableName("table")
        def column = new AddColumnConfig()
        column.setName("column")
        column.setType("int")
        def constraints = new ConstraintsConfig()
        constraints.setReferences("other_table(id)")
        constraints.setReferencedTableCatalogName("ref_catalog")
        constraints.setReferencedTableSchemaName("ref_schema")
        column.setConstraints(constraints)
        change.setColumns([column])

        when:
        def statements = change.generateStatements(new MockDatabase())

        then:
        def add = statements.find { it instanceof AddColumnStatement }
        add != null
        def fk = add.constraints.find { it instanceof ForeignKeyConstraint }
        fk != null
        fk.referencedTableCatalogName == "ref_catalog"
        fk.referencedTableSchemaName == "ref_schema"
    }

    def "drop column with a column name generates one statement"() {
        given:
        def change = new DropColumnChange()
        change.setCatalogName("catalog")
        change.setSchemaName("schema")
        change.setTableName("table")
        change.setColumnName("column")

        when:
        def statements = change.generateStatements(new MockDatabase())

        then:
        statements.length == 1
        statements[0] instanceof DropColumnStatement
        statements[0].columnName == "column"
    }

    def "drop column with a column list generates one statement per column"() {
        given:
        def change = new DropColumnChange()
        change.setCatalogName("catalog")
        change.setSchemaName("schema")
        change.setTableName("table")
        change.setColumns([new ColumnConfig(name: "one", type: "int"), new ColumnConfig(name: "two", type: "int")])

        when:
        def statements = change.generateStatements(new MockDatabase())

        then:
        statements.length == 1
        statements[0].multiple
        statements[0].columns*.columnName == ["one", "two"]
    }

    def "create index serialization clears column type and value metadata"() {
        given:
        def change = new CreateIndexChange()
        def column = new ColumnConfig()
        column.setName("column")
        column.setType("int")
        column.setAutoIncrement(true)
        column.setDefaultValue("1")
        column.setValue("2")
        change.setColumns([column])

        when:
        def value = change.getSerializableFieldValue("columns")

        then:
        value instanceof Collection
        value.every { it.type == null && it.autoIncrement == null && it.defaultValue == null && it.value == null }
    }

    def "load data validates every column and numbers the column ids"() {
        given:
        def change = new LoadDataChange()
        def first = new LoadDataColumnConfig()
        first.setName("first")
        first.setHeader("header")
        first.setIndex(1)
        def second = new LoadDataColumnConfig()
        second.setName("second")
        change.setColumns([first, second])

        when:
        def errors = change.validateColumns(new liquibase.exception.ValidationErrors())

        then:
        noExceptionThrown()
        errors.warningMessages.size() == 1
        errors.warningMessages[0].contains("column[1] (name:'first')")
        errors.warningMessages[0].contains("'index' ignored")
    }

    def "load data with a missing file and failOnError=false still reports the failure"() {
        given:
        def change = new LoadDataChange()
        change.setTableName("table")
        change.setFile("does-not-exist.csv")
        change.setChangeSet(Mock(liquibase.changelog.ChangeSet) {
            getFailOnError() >> false
        })

        when:
        change.generateStatements(new MockDatabase())

        then:
        thrown(RuntimeException)
    }

    def "execute command with a non matching os is skipped"() {
        given:
        def change = new ExecuteShellCommandChange()
        change.setOs(["not-an-os-anywhere"])

        when:
        change.finishInitialization()

        then:
        !change.shouldRunOnOs()
        change.generateStatements(new MockDatabase()).length == 0
    }
}
