package liquibase.executor.jvm

import liquibase.database.core.H2Database
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.DatabaseException
import liquibase.sql.visitor.ReplaceSqlVisitor
import liquibase.statement.core.RawSqlStatement
import spock.lang.Specification
import spock.lang.Unroll

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.ResultSetMetaData
import java.sql.SQLException

class JdbcExecutorCoverageTest extends Specification {

    private Connection connection
    private H2Database database
    private JdbcExecutor executor

    def setup() {
        connection = DriverManager.getConnection("jdbc:h2:mem:executor_cov_${UUID.randomUUID()};DB_CLOSE_DELAY=0")
        database = new H2Database()
        database.setConnection(new JdbcConnection(connection))
        executor = new JdbcExecutor()
        executor.setDatabase(database)
    }

    def cleanup() {
        connection.close()
    }

    def "execute, update and query helpers work against h2"() {
        given:
        executor.execute(new RawSqlStatement("CREATE TABLE cov (id INT, name VARCHAR(20))"))
        executor.update(new RawSqlStatement("INSERT INTO cov (id, name) VALUES (1, 'one')"))

        expect:
        executor.queryForObject(new RawSqlStatement("SELECT name FROM cov WHERE id = 1"), String.class) == "one"
        executor.queryForInt(new RawSqlStatement("SELECT COUNT(*) FROM cov")) == 1
        executor.queryForLong(new RawSqlStatement("SELECT id FROM cov WHERE id = 1")) == 1L
        executor.queryForList(new RawSqlStatement("SELECT * FROM cov")).size() == 1
        executor.queryForList(new RawSqlStatement("SELECT name FROM cov"), String.class) == ["one"]
    }

    def "update returns the number of affected rows"() {
        given:
        executor.execute(new RawSqlStatement("CREATE TABLE rows_affected (id INT)"))

        expect:
        executor.update(new RawSqlStatement("INSERT INTO rows_affected (id) VALUES (1)")) == 1
        executor.update(new RawSqlStatement("UPDATE rows_affected SET id = 2")) == 1
    }

    def "comment executes a comment statement"() {
        expect:
        executor.comment("a comment") == null
    }

    def "visitors are applied before execution"() {
        given:
        def visitor = new ReplaceSqlVisitor()
        visitor.setReplace("1")
        visitor.setWith("2")

        expect:
        executor.queryForInt(new RawSqlStatement("SELECT 1"), [visitor]) == 2
    }

    def "queryForObject rejects a result set with the wrong number of rows"() {
        given:
        executor.execute(new RawSqlStatement("CREATE TABLE empty_rows (id INT)"))

        when:
        executor.queryForObject(new RawSqlStatement("SELECT id FROM empty_rows"), Integer.class)

        then:
        thrown(DatabaseException)
    }

    def "invalid SQL is wrapped in a DatabaseException"() {
        when:
        executor.execute(new RawSqlStatement("SELECT * FROM missing_table"))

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
        executor.execute(new RawSqlStatement("CREATE TABLE extractor_test (id INT)"))
        executor.update(new RawSqlStatement("INSERT INTO extractor_test (id) VALUES (1)"))

        expect:
        executor.query(new RawSqlStatement("SELECT * FROM extractor_test"), extractor) == "found"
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
