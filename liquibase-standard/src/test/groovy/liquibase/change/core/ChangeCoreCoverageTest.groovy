package liquibase.change.core

import liquibase.change.AddColumnConfig
import liquibase.change.ColumnConfig
import liquibase.change.ConstraintsConfig
import liquibase.database.core.H2Database
import liquibase.statement.core.AddColumnStatement
import liquibase.statement.core.CreateIndexStatement
import liquibase.statement.core.CreateTableStatement
import spock.lang.Specification
import spock.lang.Unroll

class ChangeCoreCoverageTest extends Specification {

    def "create table change validates missing name and type"() {
        given:
        def change = new CreateTableChange()
        change.setTableName("t")
        change.addColumn(new ColumnConfig())

        when:
        def errors = change.validate(new H2Database())

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.contains("name") }
        errors.errorMessages.any { it.contains("type") }
    }

    def "create table change permits computed columns without a type"() {
        given:
        def change = new CreateTableChange()
        change.setTableName("t")
        change.addColumn(new ColumnConfig(name: "calc", computed: true))

        expect:
        !change.validate(new H2Database()).hasErrors()
    }

    def "create table change generates statements and inverse"() {
        given:
        def change = new CreateTableChange()
        change.setTableName("t")
        change.setRemarks("remarks")
        change.addColumn(new ColumnConfig(name: "id", type: "int"))
        def database = new H2Database()

        when:
        def statements = change.generateStatements(database)

        then:
        statements.any { it instanceof CreateTableStatement }
        change.createInverses()[0] instanceof DropTableChange
    }

    def "create table change requires foreignKeyName when references are present"() {
        given:
        def change = new CreateTableChange()
        change.setTableName("t")
        def constraints = new ConstraintsConfig()
        constraints.setReferences("other(id)")
        change.addColumn(new ColumnConfig(name: "id", type: "int", constraints: constraints))

        when:
        change.generateStatements(new H2Database())

        then:
        def error = thrown(liquibase.exception.UnexpectedLiquibaseException)
        error.message.contains("foreignKeyName")
    }

    def "add column change forwards placement and constraints"() {
        given:
        def change = new AddColumnChange()
        change.setTableName("t")
        def column = new AddColumnConfig(name: "c", type: "int")
        column.setBeforeColumn("b")
        column.setAfterColumn("a")
        column.setPosition(2)
        column.setConstraints(new ConstraintsConfig().setNullable(false).setUnique(true).setPrimaryKey(true))
        change.addColumn(column)

        when:
        def statements = change.generateStatements(new H2Database())

        then:
        def add = statements.find { it instanceof AddColumnStatement }
        add != null
        add.addBeforeColumn == "b"
        add.addAfterColumn == "a"
        add.addAtPosition == 2
    }

    def "create index change generates a create index statement"() {
        given:
        def change = new CreateIndexChange()
        change.setTableName("t")
        change.setIndexName("idx")
        change.setUnique(true)
        change.setClustered(false)
        change.addColumn(new AddColumnConfig(name: "id", type: "int"))

        when:
        def statements = change.generateStatements(new H2Database())

        then:
        statements[0] instanceof CreateIndexStatement
    }

    @Unroll
    def "create index column serialization clears type for #field"() {
        given:
        def change = new CreateIndexChange()
        def column = new AddColumnConfig(name: "id", type: "int")

        when:
        change.addColumn(column)
        def value = change.getSerializableFieldValue("columns")

        then:
        value[0].type == null
    }
}
