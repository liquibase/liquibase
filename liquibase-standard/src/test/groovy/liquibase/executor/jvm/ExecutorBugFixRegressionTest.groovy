package liquibase.executor.jvm

import liquibase.database.core.H2Database
import liquibase.database.jvm.JdbcConnection
import liquibase.statement.core.RawParameterizedSqlStatement
import liquibase.statement.core.RawSqlStatement
import spock.lang.Specification

import java.sql.DriverManager

class ExecutorBugFixRegressionTest extends Specification {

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
}
