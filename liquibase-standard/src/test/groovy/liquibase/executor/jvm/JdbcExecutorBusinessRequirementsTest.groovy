package liquibase.executor.jvm

import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.exception.DatabaseException
import liquibase.resource.ClassLoaderResourceAccessor
import liquibase.statement.core.RawParameterizedSqlStatement
import spock.lang.Specification

class JdbcExecutorBusinessRequirementsTest extends Specification {

    private Database database
    private JdbcExecutor executor
    private String url

    def setup() {
        url = "jdbc:h2:mem:executor-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        database = DatabaseFactory.getInstance().openDatabase(url, "sa", "",
                null, null, null, null, new ClassLoaderResourceAccessor())
        executor = new JdbcExecutor()
        executor.setDatabase(database)
    }

    def cleanup() {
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
}
