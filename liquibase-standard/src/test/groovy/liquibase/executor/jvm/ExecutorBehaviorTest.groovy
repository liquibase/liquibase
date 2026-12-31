package liquibase.executor.jvm

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.ResultSetMetaData
import java.sql.SQLException
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.database.core.H2Database
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.DatabaseException
import liquibase.resource.ClassLoaderResourceAccessor
import liquibase.sql.visitor.ReplaceSqlVisitor
import liquibase.statement.core.RawParameterizedSqlStatement
import liquibase.statement.core.RawSqlStatement
import spock.lang.Specification
import spock.lang.Unroll

class ExecutorBehaviorTest extends Specification {

    // ---- merged from ExecutorBugFixRegressionTest.groovy ----


    def "list parameters are expanded into consecutive placeholders"() {
        given:
        def connection = DriverManager.getConnection("jdbc:h2:mem:executor_param_list;DB_CLOSE_DELAY=-1")
        def database = new H2Database()
        database.setConnection(new JdbcConnection(connection))
        def executor = new JdbcExecutor()
        executor.setDatabase(database)
        executor.execute(new RawSqlStatement("CREATE TABLE param_list (a VARCHAR(20), b VARCHAR(20), c VARCHAR(20))"))

        when:
        executor.execute(new RawParameterizedSqlStatement(
                "INSERT INTO param_list (a, b, c) VALUES (?, ?, ?)",
                ([["one", "two"], "three"] as Object[])))

        then:
        def rows = executor.queryForList(new RawSqlStatement("SELECT a, b, c FROM param_list"))
        rows.size() == 1
        rows[0]["A"] == "one"
        rows[0]["B"] == "two"
        rows[0]["C"] == "three"

        cleanup:
        connection.close()
    }

    // ---- merged from JdbcExecutorBusinessRequirementsTest.groovy ----


    private Database database
    private JdbcExecutor executor
    private String url

    def setup() {
        setup_s2()
        url = "jdbc:h2:mem:executor-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        database = DatabaseFactory.getInstance().openDatabase(url, "sa", "",
                null, null, null, null, new ClassLoaderResourceAccessor())
        executor = new JdbcExecutor()
        executor.setDatabase(database)
    }

    def cleanup() {
        cleanup_s2()
        try { database?.close() } catch (Exception ignored) {}
    }

    def "executor applies DDL, parameterized DML and reads rows"() {
        when:
        executor.execute(new RawParameterizedSqlStatement("CREATE TABLE EXEC_ACCOUNT (id INT PRIMARY KEY, name VARCHAR(50))"))
        executor.execute(new RawParameterizedSqlStatement("INSERT INTO EXEC_ACCOUNT (id, name) VALUES (?, ?)", 1, "alice"))
        executor.execute(new RawParameterizedSqlStatement("INSERT INTO EXEC_ACCOUNT (id, name) VALUES (?, ?)", 2, "bob"))

        then:
        executor.queryForInt(new RawParameterizedSqlStatement("SELECT COUNT(*) FROM EXEC_ACCOUNT")) == 2
        executor.queryForLong(new RawParameterizedSqlStatement("SELECT COUNT(*) FROM EXEC_ACCOUNT")) == 2L
        executor.queryForObject(new RawParameterizedSqlStatement("SELECT name FROM EXEC_ACCOUNT WHERE id = ?", 1), String.class) == "alice"
        def rows = executor.queryForList(new RawParameterizedSqlStatement("SELECT id, name FROM EXEC_ACCOUNT ORDER BY id"))
        rows.size() == 2
        rows[0]["ID"] == 1
        rows[1]["NAME"] == "bob"
    }

    def "executor applies parameterized updates"() {
        given:
        executor.execute(new RawParameterizedSqlStatement("CREATE TABLE EXEC_UPDATE (id INT, name VARCHAR(50))"))
        executor.execute(new RawParameterizedSqlStatement("INSERT INTO EXEC_UPDATE (id, name) VALUES (1, 'old')"))

        when:
        executor.execute(new RawParameterizedSqlStatement("UPDATE EXEC_UPDATE SET name = ? WHERE id = ?", "new", 1))

        then:
        executor.queryForObject(new RawParameterizedSqlStatement("SELECT name FROM EXEC_UPDATE WHERE id = 1"), String.class) == "new"
    }

    def "executor binds null and unicode parameters"() {
        given:
        executor.execute(new RawParameterizedSqlStatement("CREATE TABLE EXEC_PARAMS (id INT, note VARCHAR(100), flag BOOLEAN)"))

        when:
        executor.execute(new RawParameterizedSqlStatement(
                "INSERT INTO EXEC_PARAMS (id, note, flag) VALUES (?, ?, ?)", 1, null, true))
        executor.execute(new RawParameterizedSqlStatement(
                "INSERT INTO EXEC_PARAMS (id, note, flag) VALUES (?, ?, ?)", 2, "héllo", false))
        def rows = executor.queryForList(new RawParameterizedSqlStatement("SELECT id, note, flag FROM EXEC_PARAMS ORDER BY id"))

        then:
        rows.size() == 2
        rows[0]["NOTE"] == null
        rows[0]["FLAG"] == true
        rows[1]["NOTE"] == "héllo"
        rows[1]["FLAG"] == false
    }

    def "invalid SQL is reported as a DatabaseException"() {
        when:
        executor.execute(new RawParameterizedSqlStatement("SELECT * FROM MISSING_TABLE"))

        then:
        thrown(DatabaseException)
    }

    // ---- merged from JdbcExecutorCoverageTest.groovy ----


    private Connection connection
    private H2Database database_s2
    private JdbcExecutor executor_s2

    private void setup_s2() {
        connection = DriverManager.getConnection("jdbc:h2:mem:executor_cov_${UUID.randomUUID()};DB_CLOSE_DELAY=0")
        database_s2 = new H2Database()
        database_s2.setConnection(new JdbcConnection(connection))
        executor_s2 = new JdbcExecutor()
        executor_s2.setDatabase(database_s2)
    }

    private void cleanup_s2() {
        connection.close()
    }

    def "execute, update and query helpers work against h2"() {
        given:
        executor_s2.execute(new RawSqlStatement("CREATE TABLE cov (id INT, name VARCHAR(20))"))
        executor_s2.update(new RawSqlStatement("INSERT INTO cov (id, name) VALUES (1, 'one')"))

        expect:
        executor_s2.queryForObject(new RawSqlStatement("SELECT name FROM cov WHERE id = 1"), String.class) == "one"
        executor_s2.queryForInt(new RawSqlStatement("SELECT COUNT(*) FROM cov")) == 1
        executor_s2.queryForLong(new RawSqlStatement("SELECT id FROM cov WHERE id = 1")) == 1L
        executor_s2.queryForList(new RawSqlStatement("SELECT * FROM cov")).size() == 1
        executor_s2.queryForList(new RawSqlStatement("SELECT name FROM cov"), String.class) == ["one"]
    }

    def "update returns the number of affected rows"() {
        given:
        executor_s2.execute(new RawSqlStatement("CREATE TABLE rows_affected (id INT)"))

        expect:
        executor_s2.update(new RawSqlStatement("INSERT INTO rows_affected (id) VALUES (1)")) == 1
        executor_s2.update(new RawSqlStatement("UPDATE rows_affected SET id = 2")) == 1
    }

    def "comment executes a comment statement"() {
        expect:
        executor_s2.comment("a comment") == null
    }

    def "visitors are applied before execution"() {
        given:
        def visitor = new ReplaceSqlVisitor()
        visitor.setReplace("1")
        visitor.setWith("2")

        expect:
        executor_s2.queryForInt(new RawSqlStatement("SELECT 1"), [visitor]) == 2
    }

    def "queryForObject rejects a result set with the wrong number of rows"() {
        given:
        executor_s2.execute(new RawSqlStatement("CREATE TABLE empty_rows (id INT)"))

        when:
        executor_s2.queryForObject(new RawSqlStatement("SELECT id FROM empty_rows"), Integer.class)

        then:
        thrown(DatabaseException)
    }

    def "invalid SQL is wrapped in a DatabaseException"() {
        when:
        executor_s2.execute(new RawSqlStatement("SELECT * FROM missing_table"))

        then:
        def exception = thrown(DatabaseException)
        exception.message.contains("MISSING_TABLE")
    }

    def "query with a custom ResultSetExtractor returns its result"() {
        given:
        def extractor = new ResultSetExtractor() {
            @Override
            Object extractData(ResultSet rs) throws SQLException {
                return rs.next() ? "found" : "missing"
            }
        }
        executor_s2.execute(new RawSqlStatement("CREATE TABLE extractor_test (id INT)"))
        executor_s2.update(new RawSqlStatement("INSERT INTO extractor_test (id) VALUES (1)"))

        expect:
        executor_s2.query(new RawSqlStatement("SELECT * FROM extractor_test"), extractor) == "found"
    }

    @Unroll
    def "column map row mapper handles case sensitivity #caseSensitive"() {
        given:
        def metadata = Mock(ResultSetMetaData) {
            getColumnCount() >> 2
            getColumnLabel(1) >> "id"
            getColumnLabel(2) >> "name"
        }
        def rs = Mock(ResultSet) {
            getMetaData() >> metadata
            getObject(1) >> 1
            getObject(2) >> "a"
        }

        when:
        def row = new ColumnMapRowMapper(caseSensitive).mapRow(rs, 0)

        then:
        row[caseSensitive ? "id" : "ID"] == 1
        row[caseSensitive ? "name" : "NAME"] == "a"

        where:
        caseSensitive << [true, false]
    }

    @Unroll
    def "row mapper result set extractor honors rowsExpected #rowsExpected"() {
        given:
        def metadata = Mock(ResultSetMetaData) {
            getColumnCount() >> 1
            getColumnLabel(1) >> "id"
        }
        def rs = Mock(ResultSet) {
            getMetaData() >> metadata
            getObject(1) >> 1
            next() >>> [true, true, false]
        }
        def extractor = new RowMapperResultSetExtractor(new ColumnMapRowMapper(false), rowsExpected)

        expect:
        extractor.extractData(rs).size() == 2

        where:
        rowsExpected << [0, 2]
    }

    @Unroll
    def "single column row mapper returns #requiredType values"() {
        given:
        def metadata = Mock(ResultSetMetaData) {
            getColumnCount() >> 1
            getColumnTypeName(1) >> "VARCHAR"
        }
        def rs = Mock(ResultSet) {
            getMetaData() >> metadata
            getString(1) >> "42"
            getBoolean(1) >> true
            getInt(1) >> 42
            getDate(1) >> java.sql.Date.valueOf("2020-01-01")
            getBigDecimal(1) >> new BigDecimal("42.5")
        }
        def mapper = new SingleColumnRowMapper(requiredType)

        expect:
        mapper.mapRow(rs, 0) == expected

        where:
        requiredType      | expected
        String.class      | "42"
        Boolean.class     | true
        Integer.class     | 42
        java.sql.Date.class | java.sql.Date.valueOf("2020-01-01")
        BigDecimal.class  | new BigDecimal("42.5")
    }

    def "single column row mapper rejects result sets with zero or many columns"() {
        given:
        def mapper = new SingleColumnRowMapper()
        def zero = Mock(ResultSet) {
            getMetaData() >> Mock(ResultSetMetaData) { getColumnCount() >> 0 }
        }
        def many = Mock(ResultSet) {
            getMetaData() >> Mock(ResultSetMetaData) { getColumnCount() >> 2 }
        }

        when:
        mapper.mapRow(zero, 0)

        then:
        def zeroException = thrown(SQLException)
        zeroException.message.contains("no columns")

        when:
        mapper.mapRow(many, 0)

        then:
        def manyException = thrown(SQLException)
        manyException.message.contains("too many columns")
    }
}
