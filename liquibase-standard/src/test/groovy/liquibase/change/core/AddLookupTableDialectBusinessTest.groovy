package liquibase.change.core

import liquibase.database.core.DB2Database
import liquibase.database.core.Db2zDatabase
import liquibase.database.core.InformixDatabase
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.SybaseASADatabase
import liquibase.sqlgenerator.SqlGeneratorFactory
import liquibase.statement.core.CreateTableStatement
import spock.lang.Specification
import spock.lang.Unroll

class AddLookupTableDialectBusinessTest extends Specification {

    private AddLookupTableChange lookupChange() {
        def change = new AddLookupTableChange()
        change.existingTableName = "person"
        change.existingColumnName = "state"
        change.newTableName = "state_lookup"
        change.newColumnName = "state_code"
        change.newColumnDataType = "char(2)"
        change.constraintName = "fk_person_state"
        return change
    }

    private List<String> sql(AddLookupTableChange change, database) {
        return SqlGeneratorFactory.getInstance()
                .generateSql(change.generateStatements(database), database)
                .collect { it.toString() }
    }

    @Unroll
    def "lookup table uses SELECT INTO on #databaseName"() {
        given:
        def database = databaseInstance

        when:
        def statements = sql(lookupChange(), database)

        then:
        statements.first().toUpperCase().contains("SELECT DISTINCT")
        statements.first().toUpperCase().contains(" INTO ")
        !statements.first().toUpperCase().contains("CREATE TABLE")

        where:
        databaseName         | databaseInstance
        "Microsoft SQL Server" | new MSSQLDatabase()
        "SAP Sybase ASA"       | new SybaseASADatabase()
    }

    def "DB2 lookup table creates an empty table and fills it before reorganizing"() {
        given:
        def database = new DB2Database()

        when:
        def statements = sql(lookupChange(), database)

        then:
        statements.first().toUpperCase().contains("WITH NO DATA")
        statements.any { it.toUpperCase().contains("INSERT INTO") }
        statements.count { it.toUpperCase().contains("REORG") } >= 2
    }

    def "Informix lookup table declares the target column type and insert column list"() {
        given:
        def database = new InformixDatabase()

        when:
        def statements = sql(lookupChange(), database)

        then:
        statements.first().toUpperCase().contains("CREATE TABLE")
        statements.first().contains("state_code")
        statements.first().contains("char(2)")
        statements.any { it.contains("( state_code ) SELECT DISTINCT state") }
    }

    def "Db2z lookup table creates a typed not-null column without a separate not-null change"() {
        given:
        def database = new Db2zDatabase()
        def change = lookupChange()
        def generated = change.generateStatements(database)

        when:
        def statements = SqlGeneratorFactory.getInstance().generateSql(generated, database).collect { it.toString() }

        then:
        generated.first() instanceof CreateTableStatement
        statements.first().toUpperCase().contains("CREATE TABLE")
        statements.any { it.toUpperCase().contains("NOT NULL") }
        !statements.any { it.toUpperCase().contains("WITH NO DATA") }
        !statements.any { it.toUpperCase().contains("REORG") }
    }

    def "Oracle lookup table does not emit a separate add-not-null change"() {
        given:
        def database = new OracleDatabase()

        when:
        def generated = lookupChange().generateStatements(database)
        def statements = SqlGeneratorFactory.getInstance().generateSql(generated, database).collect { it.toString() }

        then:
        statements.first().toUpperCase().contains("CREATE TABLE")
        statements.size() == 3
    }
}
