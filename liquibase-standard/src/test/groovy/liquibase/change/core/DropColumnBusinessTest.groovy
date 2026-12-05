package liquibase.change.core

import liquibase.change.AddColumnConfig
import liquibase.database.core.DB2Database
import liquibase.database.core.SQLiteDatabase
import liquibase.statement.core.DropColumnStatement
import liquibase.statement.core.ReorganizeTableStatement
import spock.lang.Specification

class DropColumnBusinessTest extends Specification {

    def "single column drop reorganizes DB2"() {
        given:
        def change = new DropColumnChange()
        change.catalogName = "cat"
        change.schemaName = "app"
        change.tableName = "account"
        change.columnName = "legacy"

        when:
        def statements = change.generateStatements(new DB2Database())

        then:
        statements.length == 2
        statements[0] instanceof DropColumnStatement
        ((DropColumnStatement) statements[0]).columnName == "legacy"
        statements[1] instanceof ReorganizeTableStatement
    }

    def "multiple column drop creates one grouped statement"() {
        given:
        def change = new DropColumnChange()
        change.catalogName = "cat"
        change.schemaName = "app"
        change.tableName = "account"
        change.addColumn(new AddColumnConfig().setName("first"))
        change.addColumn(new AddColumnConfig().setName("second"))

        when:
        def statements = change.generateStatements(new DB2Database())

        then:
        statements.length == 2
        statements[0] instanceof DropColumnStatement
        ((DropColumnStatement) statements[0]).columns*.columnName == ["first", "second"]
        statements[1] instanceof ReorganizeTableStatement
    }

    def "SQLite validation requires table and column name"() {
        given:
        def change = new DropColumnChange()

        when:
        def errors = change.validate(new SQLiteDatabase())

        then:
        errors.hasErrors()
        errors.errorMessages.size() == 2
    }

    def "SQLite supports and marks drop-column as volatile"() {
        expect:
        new DropColumnChange().supports(new SQLiteDatabase())
        new DropColumnChange().generateStatementsVolatile(new SQLiteDatabase())
        !new DropColumnChange().supports(new liquibase.database.core.Db2zDatabase())
    }
}
