package liquibase.change.core

import liquibase.database.core.H2Database
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.SQLiteDatabase
import liquibase.sqlgenerator.SqlGeneratorFactory
import liquibase.statement.core.CreateViewStatement
import liquibase.statement.core.DropViewStatement
import spock.lang.Specification

class CreateViewBusinessRulesTest extends Specification {

    def "validation requires exactly one view definition source"() {
        given:
        def change = new CreateViewChange()
        change.viewName = "active_accounts"

        when:
        def neither = change.validate(new H2Database())
        change.selectQuery = "select * from account"
        def selectOnly = change.validate(new H2Database())
        then:
        neither.hasErrors()
        !selectOnly.hasErrors()
    }

    def "SQLite replaces a view by dropping it first"() {
        given:
        def change = new CreateViewChange()
        change.viewName = "active_accounts"
        change.selectQuery = "select * from account where active = true"
        change.replaceIfExists = true

        when:
        def statements = change.generateStatements(new SQLiteDatabase())

        then:
        statements.size() == 2
        statements[0] instanceof DropViewStatement
        statements[1] instanceof CreateViewStatement
        !((CreateViewStatement) statements[1]).isReplaceIfExists()
    }

    def "databases that support replace keep a single create-or-replace statement"() {
        given:
        def change = new CreateViewChange()
        change.viewName = "active_accounts"
        change.selectQuery = "select * from account where active = true"
        change.replaceIfExists = true

        when:
        def statements = change.generateStatements(new H2Database())

        then:
        statements.size() == 1
        statements[0] instanceof CreateViewStatement
        ((CreateViewStatement) statements[0]).isReplaceIfExists()
    }

    def "view remarks are emitted only for supported databases"() {
        given:
        def change = new CreateViewChange()
        change.viewName = "active_accounts"
        change.selectQuery = "select * from account where active = true"
        change.remarks = "active account view"

        when:
        def mssql = SqlGeneratorFactory.getInstance()
                .generateSql(change.generateStatements(new MSSQLDatabase()), new MSSQLDatabase())
                .collect { it.toString().toUpperCase() }
        def h2 = change.generateStatements(new H2Database())

        then:
        mssql.any { it.contains("SYS.SP_UPDATEEXTENDEDPROPERTY") && it.contains("ACTIVE ACCOUNT VIEW") }
        h2.size() == 1
    }

    def "view inverse drops the same schema-qualified view"() {
        given:
        def change = new CreateViewChange()
        change.schemaName = "app"
        change.viewName = "active_accounts"
        change.selectQuery = "select * from account"

        when:
        def inverses = change.createInverses()

        then:
        inverses.length == 1
        inverses[0] instanceof DropViewChange
        ((DropViewChange) inverses[0]).viewName == "active_accounts"
        ((DropViewChange) inverses[0]).schemaName == "app"
    }
}
