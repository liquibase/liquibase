package liquibase.change.core

import liquibase.change.AddColumnConfig
import liquibase.change.ConstraintsConfig
import liquibase.database.core.MySQLDatabase
import liquibase.statement.DatabaseFunction
import liquibase.sqlgenerator.core.AddDefaultValueGenerator
import liquibase.sqlgenerator.SqlGeneratorFactory
import spock.lang.Specification

class AddColumnDefaultValueBusinessTest extends Specification {

    def "MySQL keeps a numeric default when adding a not-null column with data"() {
        given:
        def database = new MySQLDatabase()
        def constraints = new ConstraintsConfig().setNullable(false)
        def column = new AddColumnConfig()
                .setName("status")
                .setType("int")
                .setValue("1")
                .setDefaultValueNumeric(42)
        column.setConstraints(constraints)
        def change = new AddColumnChange()
        change.tableName = "account"
        change.addColumn(column)

        when:
        def statements = change.generateStatements(database)
        def sql = SqlGeneratorFactory.getInstance().generateSql(statements, database).collect { it.toString() }

        then:
        statements.size() == 4
        sql.first().toUpperCase().contains("ALTER TABLE ACCOUNT ADD STATUS")
        sql.any { it.contains("NOT NULL") }
        sql.any { it.toUpperCase().contains("DEFAULT 42") }
        //the literal-default restore does not pass the column type; only computed defaults need it
        ((liquibase.statement.core.AddDefaultValueStatement) statements[3]).columnDataType == null
    }

    def "MySQL computed default keeps the column NOT NULL"() {
        given:
        def database = new MySQLDatabase() {
            @Override
            int getDatabaseMajorVersion() { 5 }

            @Override
            int getDatabaseMinorVersion() { 7 }
        }
        def constraints = new ConstraintsConfig().setNullable(false)
        def column = new AddColumnConfig()
                .setName("created_at")
                .setType("datetime")
                .setValue("CURRENT_TIMESTAMP")
                .setDefaultValueComputed(new DatabaseFunction("CURRENT_TIMESTAMP"))
        column.setConstraints(constraints)
        def change = new AddColumnChange()
        change.tableName = "account"
        change.addColumn(column)

        when:
        def statements = change.generateStatements(database)
        def defaultStatement = (liquibase.statement.core.AddDefaultValueStatement) statements[3]
        def sql = SqlGeneratorFactory.getInstance().generateSql(statements, database).collect { it.toString() }

        then:
        defaultStatement.notNull
        sql.any { it.contains("NOT NULL DEFAULT CURRENT_TIMESTAMP") }
    }

    def "MySQL accepts numeric boolean defaults for a not-null column"() {
        given:
        def database = new MySQLDatabase()
        def constraints = new ConstraintsConfig().setNullable(false)
        def column = new AddColumnConfig()
                .setName("active")
                .setType("boolean")
                .setValue("1")
                .setDefaultValueNumeric(0)
        column.setConstraints(constraints)
        def change = new AddColumnChange()
        change.tableName = "account"
        change.addColumn(column)

        when:
        def statements = change.generateStatements(database)
        def defaultStatement = (liquibase.statement.core.AddDefaultValueStatement) statements[3]
        def errors = new AddDefaultValueGenerator().validate(defaultStatement, database, null)

        then:
        !errors.hasErrors()
        defaultStatement.defaultValue == 0
    }

    def "MySQL restores literal defaults on a not-null column without triggering the type check"() {
        given: "scenarios that ran fine on main: a numeric default on a varchar column, a string default on a boolean column"
        def database = new MySQLDatabase()
        def constraints = new ConstraintsConfig().setNullable(false)
        def column = new AddColumnConfig()
                .setName("code")
                .setType(columnType)
                .setValue("1")
        column.setConstraints(constraints)
        setDefault(column)

        def change = new AddColumnChange()
        change.tableName = "account"
        change.addColumn(column)

        when:
        def statements = change.generateStatements(database)
        def defaultStatement = (liquibase.statement.core.AddDefaultValueStatement) statements[3]
        def errors = new AddDefaultValueGenerator().validate(defaultStatement, database, null)
        def sql = SqlGeneratorFactory.getInstance().generateSql(statements, database).collect { it.toString() }

        then:
        !errors.hasErrors()
        defaultStatement.columnDataType == null
        sql.any { it.toUpperCase().contains("SET DEFAULT") }

        where:
        columnType    | setDefault
        "varchar(10)" | { AddColumnConfig c -> c.setDefaultValueNumeric(0) }
        "boolean"     | { AddColumnConfig c -> c.setDefaultValue("1") }
    }

    def "numeric boolean defaults are rejected for native boolean databases"() {
        given:
        def database = new liquibase.database.core.PostgresDatabase()
        def change = new AddDefaultValueChange()
        change.tableName = "account"
        change.columnName = "active"
        change.columnDataType = "boolean"
        change.defaultValueNumeric = "0"

        when:
        def statement = (liquibase.statement.core.AddDefaultValueStatement) change.generateStatements(database)[0]
        def errors = new AddDefaultValueGenerator().validate(statement, database, null)

        then:
        errors.hasErrors()
    }

    def "non-MySQL databases keep the default in the add-column statement"() {
        given:
        def database = new liquibase.database.core.H2Database()
        def constraints = new ConstraintsConfig().setNullable(false)
        def column = new AddColumnConfig()
                .setName("status")
                .setType("int")
                .setValue("1")
                .setDefaultValueNumeric(42)
        column.setConstraints(constraints)
        def change = new AddColumnChange()
        change.tableName = "account"
        change.addColumn(column)

        when:
        def statements = change.generateStatements(database)
        def sql = SqlGeneratorFactory.getInstance().generateSql(statements, database).collect { it.toString() }

        then:
        statements.size() == 3
        sql.any { it.toUpperCase().contains("DEFAULT 42") }
    }
}
