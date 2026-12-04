package liquibase.sqlgenerator.core

import liquibase.database.core.H2Database
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.statement.AutoIncrementConstraint
import liquibase.statement.core.AddColumnStatement
import liquibase.statement.core.CreateSequenceStatement
import liquibase.statement.core.AlterSequenceStatement
import spock.lang.Specification
import spock.lang.Unroll

class SqlGeneratorValidationCoverageTest extends Specification {

    def "add column validation rejects mysql non-primary identity"() {
        given:
        def statement = new AddColumnStatement(null, null, "t", "c", "int", null,
                new AutoIncrementConstraint("c"))
        def generator = new AddColumnGenerator()

        when:
        def errors = generator.validate(statement, new MySQLDatabase(), null)

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.contains("non-primary key identity") }
    }

    @Unroll
    def "add column validation checks disallowed placement on #database"() {
        given:
        def statement = new AddColumnStatement(null, null, "t", "c", "int", null)
        statement.setAddAfterColumn("other")
        statement.setAddBeforeColumn("other")
        statement.setAddAtPosition(1)

        when:
        def errors = new AddColumnGenerator().validate(statement, database, null)

        then:
        errors.hasErrors()

        where:
        database << [new PostgresDatabase(), new H2Database()]
    }

    def "create sequence validation rejects unsupported ordered sequences"() {
        given:
        def statement = new CreateSequenceStatement(null, null, "seq")
        statement.setOrdered(true)

        when:
        def errors = new CreateSequenceGenerator().validate(statement, new PostgresDatabase(), null)

        then:
        errors.hasErrors()
    }

    def "create sequence generates postgres if-not-exists for modern versions"() {
        given:
        def database = new PostgresDatabase()
        def connection = new liquibase.database.MockDatabaseConnection()
        connection.setDatabaseMajorVersion(15)
        database.setConnection(connection)
        def statement = new CreateSequenceStatement(null, null, "seq")
        statement.setStartValue(1)
        statement.setIncrementBy(2)
        statement.setCacheSize(3)
        statement.setCycle(true)

        when:
        def sql = new CreateSequenceGenerator().generateSql(statement, database, null)[0].toSql()

        then:
        sql.contains("IF NOT EXISTS")
        sql.contains("START WITH 1")
        sql.contains("INCREMENT BY 2")
        sql.contains("CACHE 3")
        sql.contains("CYCLE")
    }

    def "alter sequence generates cycle/no-cycle for postgres"() {
        given:
        def statement = new AlterSequenceStatement(null, null, "seq")
        statement.setCycle(false)
        statement.setCacheSize(0)

        when:
        def sql = new AlterSequenceGenerator().generateSql(statement, new PostgresDatabase(), null)[0].toSql()

        then:
        sql.contains("NO CYCLE")
        sql.contains("CACHE 1")
    }

    def "add column generates oracle nullable primary key syntax"() {
        given:
        def statement = new AddColumnStatement(null, null, "t", "c", "int", null,
                new liquibase.statement.PrimaryKeyConstraint("pk"),
                new liquibase.statement.NotNullConstraint("c"), new AutoIncrementConstraint("c"))

        when:
        def sql = new AddColumnGenerator().generateSql(statement, new liquibase.database.core.OracleDatabase(), null)

        then:
        sql[0].toSql().contains("PRIMARY KEY")
    }
}
