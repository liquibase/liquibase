package liquibase.precondition.core

import liquibase.GlobalConfiguration
import liquibase.Scope
import liquibase.changelog.DatabaseChangeLog
import liquibase.database.core.H2Database
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.CustomPreconditionErrorException
import liquibase.exception.CustomPreconditionFailedException
import liquibase.exception.PreconditionErrorException
import liquibase.exception.PreconditionFailedException
import liquibase.precondition.CustomPrecondition
import liquibase.precondition.CustomPreconditionWrapper
import liquibase.precondition.ErrorPrecondition
import liquibase.precondition.Precondition
import liquibase.statement.core.RawSqlStatement
import spock.lang.Specification
import spock.lang.Unroll

import java.sql.Connection
import java.sql.DriverManager

class PreconditionCoverageTest extends Specification {

    private Connection connection
    private H2Database database
    private DatabaseChangeLog changeLog

    def setup() {
        connection = DriverManager.getConnection("jdbc:h2:mem:precondition_cov_${UUID.randomUUID()};DB_CLOSE_DELAY=0")
        database = new H2Database()
        database.setConnection(new JdbcConnection(connection))
        changeLog = new DatabaseChangeLog()
        def executor = Scope.getCurrentScope().getSingleton(liquibase.executor.ExecutorService.class).getExecutor("jdbc", database)
        executor.execute(new RawSqlStatement("CREATE TABLE existing_table (id INT, name VARCHAR(20))"))
    }

    def cleanup() {
        connection.close()
    }

    def "column exists fast check accepts an existing column"() {
        given:
        def precondition = new ColumnExistsPrecondition()
        precondition.setTableName("existing_table")
        precondition.setColumnName("id")

        expect:
        precondition.check(database, changeLog, null, null) == null
    }

    def "column exists fast check rejects a missing column"() {
        given:
        def precondition = new ColumnExistsPrecondition()
        precondition.setTableName("existing_table")
        precondition.setColumnName("missing")

        when:
        precondition.check(database, changeLog, null, null)

        then:
        def exception = thrown(PreconditionFailedException)
        exception.failedPreconditions.any { it.message.contains("does not exist") }
    }

    def "column exists can fall back to the snapshot lookup for unusual column names"() {
        given:
        def precondition = new ColumnExistsPrecondition()
        precondition.setTableName("existing_table")
        precondition.setColumnName("id desc")

        when:
        precondition.check(database, changeLog, null, null)

        then:
        thrown(PreconditionFailedException)
    }

    @Unroll
    def "sql precondition validates #expected against #sql"() {
        given:
        def precondition = new SqlPrecondition()
        precondition.setSql(sql)
        precondition.setExpectedResult(expected)

        when:
        precondition.check(database, changeLog, null, null)

        then:
        noExceptionThrown()

        where:
        sql                          | expected
        "SELECT COUNT(*) FROM existing_table" | "0"
        "SELECT 1;"                  | "1"
    }

    def "sql precondition fails on a mismatched expected result"() {
        given:
        def precondition = new SqlPrecondition()
        precondition.setSql("SELECT 1")
        precondition.setExpectedResult("2")

        when:
        precondition.check(database, changeLog, null, null)

        then:
        def exception = thrown(PreconditionFailedException)
        exception.failedPreconditions.any { it.message.contains("Expected '2'") }
    }

    def "sql precondition can be disabled"() {
        given:
        def precondition = new SqlPrecondition()
        precondition.setSql("SELECT 1")
        precondition.setExpectedResult("1")

        when:
        def validation = Scope.child(
                [(GlobalConfiguration.ALLOW_SQL_PRECONDITION.getKey()): false],
                { precondition.validate(database) } as Scope.ScopedRunnerWithReturn)

        then:
        validation.hasErrors()

        when:
        Scope.child(
                [(GlobalConfiguration.ALLOW_SQL_PRECONDITION.getKey()): false],
                { precondition.check(database, changeLog, null, null) } as Scope.ScopedRunner)

        then:
        thrown(PreconditionErrorException)
    }

    def "custom precondition invokes a passing implementation"() {
        given:
        def precondition = new CustomPreconditionWrapper()
        precondition.setClassName(PassingCustomPrecondition.class.name)

        expect:
        precondition.check(database, changeLog, null, null) == null
    }

    def "custom precondition wraps a failing implementation"() {
        given:
        def precondition = new CustomPreconditionWrapper()
        precondition.setClassName(FailingCustomPrecondition.class.name)

        when:
        precondition.check(database, changeLog, null, null)

        then:
        def exception = thrown(PreconditionFailedException)
        exception.failedPreconditions.any { it.message.contains("Custom Precondition Failed") }
    }

    def "custom precondition wraps an error implementation"() {
        given:
        def precondition = new CustomPreconditionWrapper()
        precondition.setClassName(ErrorCustomPrecondition.class.name)

        when:
        precondition.check(database, changeLog, null, null)

        then:
        thrown(PreconditionErrorException)
    }

    def "custom precondition rejects an unknown class"() {
        given:
        def precondition = new CustomPreconditionWrapper()
        precondition.setClassName("not.a.real.Class")

        when:
        precondition.check(database, changeLog, null, null)

        then:
        def exception = thrown(PreconditionFailedException)
        exception.failedPreconditions.any { it.message.contains("Could not open custom precondition class") }
    }

    def "custom precondition can be disabled"() {
        given:
        def precondition = new CustomPreconditionWrapper()
        precondition.setClassName(PassingCustomPrecondition.class.name)

        when:
        def validation = Scope.child(
                [(GlobalConfiguration.ALLOW_CUSTOM_CHANGE.getKey()): false],
                { precondition.validate(database) } as Scope.ScopedRunnerWithReturn)

        then:
        validation.hasErrors()

        when:
        Scope.child(
                [(GlobalConfiguration.ALLOW_CUSTOM_CHANGE.getKey()): false],
                { precondition.check(database, changeLog, null, null) } as Scope.ScopedRunner)

        then:
        thrown(PreconditionErrorException)
    }

    @Unroll
    def "precondition container parses onFail #value"() {
        given:
        def container = new PreconditionContainer()

        when:
        container.setOnFail(value)

        then:
        container.onFail.toString() == value

        where:
        value << ["HALT", "CONTINUE", "MARK_RAN", "WARN"]
    }

    @Unroll
    def "precondition container parses onError #value"() {
        given:
        def container = new PreconditionContainer()

        when:
        container.setOnError(value)

        then:
        container.onError.toString() == value

        where:
        value << ["HALT", "CONTINUE", "MARK_RAN", "WARN"]
    }

    @Unroll
    def "precondition container parses onSqlOutput #value"() {
        given:
        def container = new PreconditionContainer()

        when:
        container.setOnSqlOutput(value)

        then:
        container.onSqlOutput.toString() == value

        where:
        value << ["IGNORE", "TEST", "FAIL"]
    }

    def "precondition container rejects unknown fail and error options"() {
        given:
        def container = new PreconditionContainer()

        when:
        container.setOnFail("unknown")

        then:
        thrown(RuntimeException)

        when:
        container.setOnError("unknown")

        then:
        thrown(RuntimeException)

        when:
        container.setOnSqlOutput("unknown")

        then:
        thrown(RuntimeException)
    }

    def "precondition container warns on a failed nested precondition"() {
        given:
        def container = new PreconditionContainer()
        container.setOnFail("WARN")
        def missing = new TableExistsPrecondition()
        missing.setTableName("missing_table")
        container.addNestedPrecondition(missing)

        expect:
        container.check(database, changeLog, null, null) == null
    }

    def "precondition container halts on a failed nested precondition by default"() {
        given:
        def container = new PreconditionContainer()
        def missing = new TableExistsPrecondition()
        missing.setTableName("missing_table")
        container.addNestedPrecondition(missing)

        when:
        container.check(database, changeLog, null, null)

        then:
        thrown(PreconditionFailedException)
    }
}

class PassingCustomPrecondition implements CustomPrecondition {
    void check(liquibase.database.Database database) throws CustomPreconditionFailedException, CustomPreconditionErrorException {
    }
}

class FailingCustomPrecondition implements CustomPrecondition {
    void check(liquibase.database.Database database) throws CustomPreconditionFailedException, CustomPreconditionErrorException {
        throw new CustomPreconditionFailedException("failed")
    }
}

class ErrorCustomPrecondition implements CustomPrecondition {
    void check(liquibase.database.Database database) throws CustomPreconditionFailedException, CustomPreconditionErrorException {
        throw new CustomPreconditionErrorException("error")
    }
}
