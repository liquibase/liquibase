package liquibase.change.core

import liquibase.change.AddColumnConfig
import liquibase.change.ConstraintsConfig
import liquibase.database.core.MySQLDatabase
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
        ((liquibase.statement.core.AddDefaultValueStatement) statements[3]).columnDataType == "int"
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
