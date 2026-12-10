package liquibase.change.core

import liquibase.database.core.DerbyDatabase
import liquibase.database.core.Db2zDatabase
import liquibase.database.core.H2Database
import liquibase.database.core.MariaDBDatabase
import liquibase.database.core.MySQLDatabase
import liquibase.sqlgenerator.SqlGeneratorFactory
import spock.lang.Specification
import spock.lang.Unroll

class MergeColumnChangeBusinessTest extends Specification {

    private MergeColumnChange change() {
        def change = new MergeColumnChange()
        change.schemaName = "app"
        change.tableName = "person"
        change.column1Name = "first_name"
        change.column2Name = "last_name"
        change.joinString = " "
        change.finalColumnName = "full_name"
        change.finalColumnType = "varchar(255)"
        return change
    }

    @Unroll
    def "merge concatenates #databaseName columns in the database-specific order"(database, expectedConcat) {
        when:
        def sql = SqlGeneratorFactory.getInstance()
                .generateSql(change().generateStatements(database), database)
                .collect { it.toString() }

        then:
        sql.any { it.toUpperCase().contains("UPDATE APP.PERSON SET FULL_NAME") }
        sql.any { it.contains(expectedConcat) }
        sql.count { it.toUpperCase().contains("DROP COLUMN") } == 2

        where:
        databaseName  | database                | expectedConcat
        "MySQL"       | new MySQLDatabase()     | "CONCAT_WS(' ', first_name, last_name)"
        "MariaDB"     | new MariaDBDatabase()   | "CONCAT_WS(' ', first_name, last_name)"
        "PostgreSQL"  | new liquibase.database.core.PostgresDatabase() | "first_name || ' ' || last_name"
        "H2"          | new H2Database()        | "CONCAT(first_name, CONCAT(' ', last_name))"
    }

    @Unroll
    def "merge supports #databaseName"() {
        expect:
        change().supports(database) == supported
        change().generateStatementsVolatile(database) == isVolatile

        where:
        databaseName  | database              | supported | isVolatile
        "H2"          | new H2Database()      | true      | false
        "Derby"       | new DerbyDatabase()   | false     | false
        "Db2z"        | new Db2zDatabase()    | false     | false
        "SQLite"      | new liquibase.database.core.SQLiteDatabase() | true | true
    }
}
