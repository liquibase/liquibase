package liquibase.change.core

import liquibase.database.core.DB2Database
import liquibase.database.core.Db2zDatabase
import liquibase.database.core.H2Database
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.statement.core.CreateProcedureStatement
import spock.lang.Specification
import spock.lang.Unroll

class CreateProcedureBusinessTest extends Specification {

    private CreateProcedureChange change() {
        def change = new CreateProcedureChange()
        change.catalogName = "cat"
        change.schemaName = "app"
        change.procedureName = "refresh_accounts"
        change.procedureText = "create procedure refresh_accounts as select 1"
        change.replaceIfExists = true
        return change
    }

    def "procedure statement preserves names, text and replacement flag"() {
        when:
        def statement = (CreateProcedureStatement) change().generateStatements(new H2Database())[0]

        then:
        statement.catalogName == "cat"
        statement.schemaName == "app"
        statement.procedureName == "refresh_accounts"
        statement.procedureText == "create procedure refresh_accounts as select 1"
        statement.endDelimiter == ";"
        statement.replaceIfExists
    }

    @Unroll
    def "end delimiter for #databaseName is #expected"() {
        when:
        def statement = (CreateProcedureStatement) change().generateStatements(database)[0]

        then:
        statement.endDelimiter == expected

        where:
        databaseName | database             | expected
        "H2"         | new H2Database()     | ";"
        "Oracle"     | new OracleDatabase() | "\n/"
        "DB2"        | new DB2Database()    | ""
    }

    def "path without a changeset does not read from disk"() {
        given:
        def change = change()
        change.procedureText = null
        change.path = "procedure.sql"

        when:
        def statement = (CreateProcedureStatement) change.generateStatements(new H2Database())[0]

        then:
        statement.procedureText == "NO CHANGESET"
    }

    @Unroll
    def "replace-if-exists support for #databaseName is #expected"() {
        expect:
        CreateProcedureChange.databaseSupportsReplaceIfExists(database) == expected

        where:
        databaseName | database              | expected
        "MSSQL"      | new MSSQLDatabase()   | true
        "MySQL"      | new MySQLDatabase()   | true
        "DB2"        | new DB2Database()     | true
        "Postgres"   | new PostgresDatabase()| true
        "Oracle"     | new OracleDatabase()  | false
        "H2"         | new H2Database()      | false
    }

    @Unroll
    def "Db2z replace-if-exists support for version #major minor #minor is #expected"() {
        given:
        def version = major
        def minorVersion = minor
        def database = new Db2zDatabase() {
            @Override
            int getDatabaseMajorVersion() { version }

            @Override
            int getDatabaseMinorVersion() { minorVersion }
        }

        expect:
        CreateProcedureChange.databaseSupportsReplaceIfExists(database) == expected

        where:
        major | minor | expected
        11    | 0     | false
        12    | 0     | false
        12    | 1     | true
        13    | 0     | true
    }
}
