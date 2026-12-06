package liquibase.database.jvm

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement
import spock.lang.Specification

class JdbcConnectionBusinessRequirementsTest extends Specification {

    private Connection jdbc
    private JdbcConnection connection
    private String url

    def setup() {
        url = "jdbc:h2:mem:jdbc-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        jdbc = DriverManager.getConnection(url, "sa", "")
        connection = new JdbcConnection(jdbc)
    }

    def cleanup() {
        try { connection?.close() } catch (Exception ignored) {}
    }

    def "jdbc connection exposes database metadata and identity"() {
        expect:
        connection.URL != null
        connection.connectionUserName == "SA"
        connection.databaseProductName.toUpperCase().contains("H2")
        connection.metaData != null
        !connection.isClosed()
    }

    def "jdbc connection executes statements and prepared statements"() {
        when:
        connection.createStatement().execute("CREATE TABLE JDBC_BUSINESS (id INT, name VARCHAR(50))")
        def prepared = connection.prepareStatement("INSERT INTO JDBC_BUSINESS (id, name) VALUES (?, ?)")
        prepared.setInt(1, 1)
        prepared.setString(2, "a")
        prepared.executeUpdate()

        then:
        connection.getAutoCommit() != null
        connection.nativeSQL("SELECT COUNT(*) FROM JDBC_BUSINESS") != null
        rowCount() == 1
    }

    def "commit persists and rollback discards a transaction"() {
        given:
        connection.createStatement().execute("CREATE TABLE JDBC_TX (id INT)")
        connection.setAutoCommit(false)

        when:
        connection.createStatement().execute("INSERT INTO JDBC_TX (id) VALUES (1)")
        connection.rollback()

        then:
        rowCount("JDBC_TX") == 0

        when:
        connection.createStatement().execute("INSERT INTO JDBC_TX (id) VALUES (2)")
        connection.commit()

        then:
        rowCount("JDBC_TX") == 1
    }

    def "savepoints and read-only state are observable"() {
        when:
        connection.setAutoCommit(false)
        def savepoint = connection.setSavepoint()
        connection.releaseSavepoint(savepoint)

        then:
        savepoint != null
        connection.isReadOnly() == false
        connection.holdability != 0
    }

    def "closed connection reports closed"() {
        when:
        connection.close()

        then:
        connection.isClosed()
    }

    private int rowCount(String table = "JDBC_BUSINESS") {
        try (Statement statement = jdbc.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            result.next()
            return result.getInt(1)
        }
    }
}
