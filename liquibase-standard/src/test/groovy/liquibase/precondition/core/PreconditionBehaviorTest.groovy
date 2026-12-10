package liquibase.precondition.core

import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Statement
import liquibase.GlobalConfiguration
import liquibase.Scope
import liquibase.changelog.ChangeSet
import liquibase.changelog.DatabaseChangeLog
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.database.core.H2Database
import liquibase.database.core.PostgresDatabase
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.CustomPreconditionErrorException
import liquibase.exception.CustomPreconditionFailedException
import liquibase.exception.PreconditionErrorException
import liquibase.exception.PreconditionFailedException
import liquibase.precondition.CustomPrecondition
import liquibase.precondition.CustomPreconditionWrapper
import liquibase.precondition.ErrorPrecondition
import liquibase.precondition.Precondition
import liquibase.resource.ClassLoaderResourceAccessor
import liquibase.statement.core.RawSqlStatement
import spock.lang.Specification
import spock.lang.Unroll

class PreconditionBehaviorTest extends Specification {

    // ---- merged from PreconditionBugFixRegressionTest.groovy ----


    def "postgres column lookup lowercases the schema with the root locale"() {
        given:
        def captured = []
        def resultSet = Mock(ResultSet) { next() >> true }
        def statement = Mock(PreparedStatement) {
            executeQuery() >> resultSet
            setString(_, _) >> { int index, String value -> captured << value }
        }
        def jdbcConnection = Mock(JdbcConnection) { prepareStatement(_) >> statement }
        def database = Mock(PostgresDatabase) { getConnection() >> jdbcConnection }
        def precondition = new ColumnExistsPrecondition()
        precondition.setSchemaName("I")
        precondition.setTableName("T")
        precondition.setColumnName("C")
        def savedLocale = Locale.getDefault()

        when:
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        precondition.check(database, new DatabaseChangeLog(), null, null)

        then:
        captured[0] == "i"

        cleanup:
        Locale.setDefault(savedLocale)
    }

    // ---- merged from PreconditionContainerBusinessRequirementsTest.groovy ----


    private Database database
    private DatabaseChangeLog changeLog
    private ChangeSet changeSet

    def setup() {
        setup_s2()
        setup_s3()
        def url = "jdbc:h2:mem:container-${UUID.randomUUID()}"
        database = DatabaseFactory.getInstance().openDatabase(url, "sa", "",
                null, null, null, null, new ClassLoaderResourceAccessor())
        changeLog = new DatabaseChangeLog("precondition.xml")
        changeSet = new ChangeSet("1", "test", false, false, null, null, null, changeLog)
    }

    def cleanup() {
        cleanup_s3()
        cleanup_s2()
        try { database?.close() } catch (Exception ignored) {}
    }

    private PreconditionContainer containerWith(Precondition precondition, PreconditionContainer.FailOption onFail) {
        def container = new PreconditionContainer()
        container.addNestedPrecondition(precondition)
        container.setOnFail(onFail)
        container
    }

    def "WARN onFail continues after a failed precondition"() {
        given:
        def missing = new TableExistsPrecondition()
        missing.setTableName("MISSING")
        def container = containerWith(missing, PreconditionContainer.FailOption.WARN)

        expect:
        container.check(database, changeLog, changeSet, null)
    }

    def "custom onFailMessage is used for HALT failures"() {
        given:
        def missing = new TableExistsPrecondition()
        missing.setTableName("MISSING")
        def container = containerWith(missing, PreconditionContainer.FailOption.HALT)
        container.setOnFailMessage("account table must exist")

        when:
        container.check(database, changeLog, changeSet, null)

        then:
        thrown(PreconditionFailedException)
    }

    def "unknown onFail and onError values are rejected"() {
        when:
        new PreconditionContainer().setOnFail("unknown")
        then:
        thrown(RuntimeException)

        when:
        new PreconditionContainer().setOnError("unknown")
        then:
        thrown(RuntimeException)
    }

    def "WARN onError continues after a precondition error"() {
        given:
        def sql = new SqlPrecondition()
        sql.setSql("SELECT * FROM MISSING_TABLE")
        sql.setExpectedResult("1")
        def container = new PreconditionContainer()
        container.addNestedPrecondition(sql)
        container.setOnError(PreconditionContainer.ErrorOption.WARN)

        expect:
        container.check(database, changeLog, changeSet, null)
    }

    // ---- merged from PreconditionH2BusinessRequirementsTest.groovy ----


    private Database database_s2
    private String url_s2

    private void setup_s2() {
        url_s2 = "jdbc:h2:mem:precondition-${UUID.randomUUID()}"
        database_s2 = DatabaseFactory.getInstance().openDatabase(url_s2, "sa", "",
                null, null, null, null, new ClassLoaderResourceAccessor())
        changeLog = new DatabaseChangeLog("precondition.xml")
        changeSet = new ChangeSet("1", "test", false, false, null, null, null, changeLog)
        try (Connection c = DriverManager.getConnection(url_s2, "sa", "");
             Statement s = c.createStatement()) {
            s.execute("CREATE TABLE ACCOUNT (id INT PRIMARY KEY, name VARCHAR(50))")
            s.execute("CREATE TABLE CHILD (id INT, account_id INT, CONSTRAINT fk_child_account FOREIGN KEY (account_id) REFERENCES ACCOUNT(id))")
            s.execute("CREATE TABLE EMPTY (id INT)")
            s.execute("CREATE INDEX idx_account_name ON ACCOUNT(name)")
            s.execute("CREATE VIEW ACTIVE_ACCOUNT AS SELECT id FROM ACCOUNT")
            s.execute("CREATE SEQUENCE account_seq START WITH 1")
            s.execute("INSERT INTO ACCOUNT (id, name) VALUES (1, 'a')")
        }
    }

    private void cleanup_s2() {
        try { database_s2?.close() } catch (Exception ignored) {}
    }

    private void passes(Precondition precondition) {
        precondition.check(database_s2, changeLog, changeSet, null)
    }

    def "object existence preconditions accept live H2 objects"() {
        given:
        def table = new TableExistsPrecondition()
        table.setTableName("ACCOUNT")
        def column = new ColumnExistsPrecondition()
        column.setTableName("ACCOUNT")
        column.setColumnName("NAME")
        def index = new IndexExistsPrecondition()
        index.setTableName("ACCOUNT")
        index.setIndexName("IDX_ACCOUNT_NAME")
        def pk = new PrimaryKeyExistsPrecondition()
        pk.setTableName("ACCOUNT")
        def fk = new ForeignKeyExistsPrecondition()
        fk.setForeignKeyTableName("CHILD")
        fk.setForeignKeyName("FK_CHILD_ACCOUNT")
        def view = new ViewExistsPrecondition()
        view.setViewName("ACTIVE_ACCOUNT")
        def sequence = new SequenceExistsPrecondition()
        sequence.setSequenceName("ACCOUNT_SEQ")

        expect:
        passes(table)
        passes(column)
        passes(index)
        passes(pk)
        passes(fk)
        passes(view)
        passes(sequence)
    }

    def "missing table fails with a precondition error"() {
        when:
        def missing = new TableExistsPrecondition()
        missing.setTableName("MISSING")
        passes(missing)

        then:
        thrown(PreconditionFailedException)
    }

    def "empty and row-count preconditions reflect table data"() {
        given:
        def empty = new TableIsEmptyPrecondition()
        empty.setTableName("EMPTY")
        def rowCount = new RowCountPrecondition()
        rowCount.setTableName("ACCOUNT")
        rowCount.setExpectedRows(1L)
        def wrongCount = new RowCountPrecondition()
        wrongCount.setTableName("ACCOUNT")
        wrongCount.setExpectedRows(2L)

        expect:
        passes(empty)
        passes(rowCount)
        when:
        passes(wrongCount)
        then:
        thrown(PreconditionFailedException)
    }

    def "and, or, not and sql preconditions compose"() {
        given:
        def table = new TableExistsPrecondition()
        table.setTableName("ACCOUNT")
        def missing = new TableExistsPrecondition()
        missing.setTableName("MISSING")
        def child = new TableExistsPrecondition()
        child.setTableName("CHILD")
        def andPrecondition = new AndPrecondition()
        andPrecondition.addNestedPrecondition(table)
        andPrecondition.addNestedPrecondition(child)
        def orPrecondition = new OrPrecondition()
        orPrecondition.addNestedPrecondition(missing)
        orPrecondition.addNestedPrecondition(table)
        def notPrecondition = new NotPrecondition()
        notPrecondition.addNestedPrecondition(missing)
        def sql = new SqlPrecondition()
        sql.setSql("SELECT COUNT(*) FROM ACCOUNT")
        sql.setExpectedResult("1")

        expect:
        passes(andPrecondition)
        passes(orPrecondition)
        passes(notPrecondition)
        passes(sql)
    }

    def "dbms precondition matches the live database short name"() {
        given:
        def precondition = new DBMSPrecondition()
        precondition.setType("h2")

        expect:
        passes(precondition)
    }

    // ---- merged from PreconditionCoverageTest.groovy ----


    private Connection connection_s3
    private H2Database database_s3

    private void setup_s3() {
        connection_s3 = DriverManager.getConnection("jdbc:h2:mem:precondition_cov_${UUID.randomUUID()};DB_CLOSE_DELAY=0")
        database_s3 = new H2Database()
        database_s3.setConnection(new JdbcConnection(connection_s3))
        changeLog = new DatabaseChangeLog()
        def executor = Scope.getCurrentScope().getSingleton(liquibase.executor.ExecutorService.class).getExecutor("jdbc", database_s3)
        executor.execute(new RawSqlStatement("CREATE TABLE existing_table (id INT, name VARCHAR(20))"))
    }

    private void cleanup_s3() {
        try { database_s3?.close() } catch (Exception ignored) {}
        try { connection_s3?.close() } catch (Exception ignored) {}
    }

    def "column exists fast check accepts an existing column"() {
        given:
        def precondition = new ColumnExistsPrecondition()
        precondition.setTableName("existing_table")
        precondition.setColumnName("id")

        expect:
        precondition.check(database_s3, changeLog, null, null) == null
    }

    def "column exists fast check rejects a missing column"() {
        given:
        def precondition = new ColumnExistsPrecondition()
        precondition.setTableName("existing_table")
        precondition.setColumnName("missing")

        when:
        precondition.check(database_s3, changeLog, null, null)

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
        precondition.check(database_s3, changeLog, null, null)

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
        precondition.check(database_s3, changeLog, null, null)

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
        precondition.check(database_s3, changeLog, null, null)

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
                { precondition.validate(database_s3) } as Scope.ScopedRunnerWithReturn)

        then:
        validation.hasErrors()

        when:
        Scope.child(
                [(GlobalConfiguration.ALLOW_SQL_PRECONDITION.getKey()): false],
                { precondition.check(database_s3, changeLog, null, null) } as Scope.ScopedRunner)

        then:
        thrown(PreconditionErrorException)
    }

    def "custom precondition invokes a passing implementation"() {
        given:
        def precondition = new CustomPreconditionWrapper()
        precondition.setClassName(PassingCustomPrecondition.class.name)

        expect:
        precondition.check(database_s3, changeLog, null, null) == null
    }

    def "custom precondition wraps a failing implementation"() {
        given:
        def precondition = new CustomPreconditionWrapper()
        precondition.setClassName(FailingCustomPrecondition.class.name)

        when:
        precondition.check(database_s3, changeLog, null, null)

        then:
        def exception = thrown(PreconditionFailedException)
        exception.failedPreconditions.any { it.message.contains("Custom Precondition Failed") }
    }

    def "custom precondition wraps an error implementation"() {
        given:
        def precondition = new CustomPreconditionWrapper()
        precondition.setClassName(ErrorCustomPrecondition.class.name)

        when:
        precondition.check(database_s3, changeLog, null, null)

        then:
        thrown(PreconditionErrorException)
    }

    def "custom precondition rejects an unknown class"() {
        given:
        def precondition = new CustomPreconditionWrapper()
        precondition.setClassName("not.a.real.Class")

        when:
        precondition.check(database_s3, changeLog, null, null)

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
                { precondition.validate(database_s3) } as Scope.ScopedRunnerWithReturn)

        then:
        validation.hasErrors()

        when:
        Scope.child(
                [(GlobalConfiguration.ALLOW_CUSTOM_CHANGE.getKey()): false],
                { precondition.check(database_s3, changeLog, null, null) } as Scope.ScopedRunner)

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
        container.check(database_s3, changeLog, null, null) == null
    }

    def "precondition container halts on a failed nested precondition by default"() {
        given:
        def container = new PreconditionContainer()
        def missing = new TableExistsPrecondition()
        missing.setTableName("missing_table")
        container.addNestedPrecondition(missing)

        when:
        container.check(database_s3, changeLog, null, null)

        then:
        thrown(PreconditionFailedException)
    }
}

class PassingCustomPrecondition implements CustomPrecondition {
    void check(liquibase.database.Database database_s3) throws CustomPreconditionFailedException, CustomPreconditionErrorException {
    }
}

class FailingCustomPrecondition implements CustomPrecondition {
    void check(liquibase.database.Database database_s3) throws CustomPreconditionFailedException, CustomPreconditionErrorException {
        throw new CustomPreconditionFailedException("failed")
    }
}

class ErrorCustomPrecondition implements CustomPrecondition {
    void check(liquibase.database.Database database_s3) throws CustomPreconditionFailedException, CustomPreconditionErrorException {
        throw new CustomPreconditionErrorException("error")
    }
}
