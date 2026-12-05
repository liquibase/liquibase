package liquibase.change.core

import liquibase.change.StandardChangeTest
import liquibase.database.core.DB2Database
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.statement.DatabaseFunction
import liquibase.statement.core.ReorganizeTableStatement
import liquibase.statement.core.SetNullableStatement
import liquibase.statement.core.UpdateStatement

public class AddNotNullConstraintChangeTest extends StandardChangeTest {

    def getConfirmationMessage() throws Exception {
        when:
        def change = new AddNotNullConstraintChange();
        change.setTableName("TABLE_NAME");
        change.setColumnName("COL_HERE");
        change.setConstraintName("COL_NN");

        then:
        change.getConfirmationMessage() == "NOT NULL constraint \"COL_NN\" has been added to TABLE_NAME.COL_HERE"
    }

    def getInverse() throws Exception {
        when:
        def change = new AddNotNullConstraintChange();
        change.setTableName("TABLE_NAME");
        change.setColumnName("COL_HERE");
        change.setConstraintName("COL_NN");
        DropNotNullConstraintChange[] reverses = change.createInverses()

        then:
        reverses.length == 1
        reverses[0].getTableName() == "TABLE_NAME"
        reverses[0].getColumnName() == "COL_HERE"
    }

    def should_generateStatements_add_update_statement_before_not_null_constraint() {
        given:
        def change = new AddNotNullConstraintChange()
        change.setTableName("table_name")
        change.setColumnName("column_name")
        change.setColumnDataType("varchar(20)")
        change.setDefaultNullValue("Hello World!")

        def database = new MySQLDatabase()

        when:
        def output = change.generateStatements(database)

        then:
        output.length == 2
        output[0] instanceof UpdateStatement
        def update = (UpdateStatement) output[0]
        update.getTableName() == "table_name"
        update.getNewColumnValues().size() == 1
        update.getNewColumnValues().get("column_name") == "Hello World!"
        update.getWhereClause() == "column_name IS NULL"

        output[1] instanceof SetNullableStatement
    }

    def "null default values skip the data backfill and only set the constraint"() {
        given:
        def change = new AddNotNullConstraintChange()
        change.tableName = "account"
        change.columnName = "status"
        change.columnDataType = "varchar(20)"
        change.defaultNullValue = value

        when:
        def statements = change.generateStatements(new MySQLDatabase())

        then:
        statements.length == 1
        statements[0] instanceof SetNullableStatement
        !((SetNullableStatement) statements[0]).isNullable()

        where:
        value << [null, "null", "NULL"]
    }

    def "DB2 reorganizes the table and propagates the validate flag"() {
        given:
        def change = new AddNotNullConstraintChange()
        change.catalogName = "cat"
        change.schemaName = "app"
        change.tableName = "account"
        change.columnName = "status"
        change.columnDataType = "varchar(20)"
        change.constraintName = "nn_account_status"
        change.validate = false

        when:
        def statements = change.generateStatements(new DB2Database())

        then:
        statements.length == 2
        statements[0] instanceof SetNullableStatement
        ((SetNullableStatement) statements[0]).constraintName == "nn_account_status"
        !((SetNullableStatement) statements[0]).isValidate()
        ((SetNullableStatement) statements[0]).catalogName == "cat"
        ((SetNullableStatement) statements[0]).schemaName == "app"
        statements[1] instanceof ReorganizeTableStatement
    }

    def "PostgreSQL boolean defaults use the B literal instead of numeric 0/1"() {
        given:
        def change = new AddNotNullConstraintChange()
        change.tableName = "account"
        change.columnName = "active"
        change.columnDataType = "BIT(1)"
        change.defaultNullValue = value

        when:
        def statements = change.generateStatements(new PostgresDatabase())
        def update = (UpdateStatement) statements[0]
        def assigned = update.getNewColumnValues().get("active")

        then:
        assigned instanceof DatabaseFunction
        ((DatabaseFunction) assigned).getValue() == expected

        where:
        value | expected
        "0"   | "B'0'"
        "1"   | "B'1'"
    }

    def "not-null inverse keeps schema and column data type"() {
        given:
        def change = new AddNotNullConstraintChange()
        change.schemaName = "app"
        change.tableName = "account"
        change.columnName = "status"
        change.columnDataType = "varchar(20)"

        when:
        def inverses = change.createInverses()

        then:
        inverses.length == 1
        inverses[0] instanceof DropNotNullConstraintChange
        ((DropNotNullConstraintChange) inverses[0]).schemaName == "app"
        ((DropNotNullConstraintChange) inverses[0]).columnDataType == "varchar(20)"
    }

    def should_generateStatements_update_statement_handle_boolean_type() {
        given:
        def change = new AddNotNullConstraintChange()
        change.setTableName("FOO")
        change.setColumnName("BAR")
        change.setColumnDataType("BOOLEAN")
        change.setDefaultNullValue("false")

        def database = new MySQLDatabase()

        when:
        def output = change.generateStatements(database)

        then:
        output.length == 2
        output[0] instanceof UpdateStatement
        def update = (UpdateStatement) output[0]
        update.getTableName() == "FOO"
        update.getNewColumnValues().size() == 1
        update.getNewColumnValues().get("BAR") == 0
        update.getWhereClause() == "BAR IS NULL"

        output[1] instanceof SetNullableStatement
    }

    def should_generateStatements_update_statement_handle_bit_1_type() {
        given:
        def change = new AddNotNullConstraintChange()
        change.setTableName("xxx")
        change.setColumnName("col_name")
        change.setColumnDataType("BIT(1)")
        change.setDefaultNullValue("1")

        def database = new MySQLDatabase()

        when:
        def output = change.generateStatements(database)

        then:
        output.length == 2
        output[0] instanceof UpdateStatement
        def update = (UpdateStatement) output[0]
        update.getTableName() == "xxx"
        update.getNewColumnValues().size() == 1
        update.getNewColumnValues().get("col_name") == 1
        update.getWhereClause() == "col_name IS NULL"

        output[1] instanceof SetNullableStatement
    }

}
