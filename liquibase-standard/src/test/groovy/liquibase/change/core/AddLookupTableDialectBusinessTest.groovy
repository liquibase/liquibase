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

    def "lookup table qualifies both schemas and generates the default foreign key name"() {
        given:
        def database = new liquibase.database.core.H2Database()
        def change = lookupChange()
        change.existingTableSchemaName = "legacy"
        change.newTableSchemaName = "lookup"
        change.constraintName = null

        when:
        def generated = change.generateStatements(database)
        def statements = SqlGeneratorFactory.getInstance().generateSql(generated, database).collect { it.toString() }

        then:
        statements.any { it.contains("legacy.person") }
        statements.any { it.contains("lookup.state_lookup") }
        statements.any { it.contains("FK_PERSON_STATE_LOOKUP") }
        change.getFinalConstraintName() == "FK_PERSON_STATE_LOOKUP"
    }

    def "Db2z lookup table requires the new column data type"() {
        given:
        def change = lookupChange()
        change.newColumnDataType = null

        when:
        def errorsWithoutType = change.validate(new Db2zDatabase())
        change.newColumnDataType = "char(2)"
        def errorsWithType = change.validate(new Db2zDatabase())

        then:
        errorsWithoutType.hasErrors()
        !errorsWithType.hasErrors()
    }

    def "HSQL does not support lookup table changes"() {
        expect:
        !new AddLookupTableChange().supports(new liquibase.database.core.HsqlDatabase())
        new AddLookupTableChange().supports(new liquibase.database.core.H2Database())
    }

    def "lookup table inverses drop the foreign key before the lookup table"() {
        when:
        def inverses = lookupChange().createInverses()

        then:
        inverses.length == 2
        inverses[0] instanceof DropForeignKeyConstraintChange
        ((DropForeignKeyConstraintChange) inverses[0]).baseTableName == "person"
        ((DropForeignKeyConstraintChange) inverses[0]).constraintName == "fk_person_state"
        inverses[1] instanceof DropTableChange
        ((DropTableChange) inverses[1]).tableName == "state_lookup"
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
