package liquibase.change

import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Liquibase
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement

class ChangeExecutionBusinessRequirementsTest extends Specification {

    private Database database
    private Liquibase liquibase
    private String url

    def setup() {
        url = "jdbc:h2:mem:change-exec-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        def accessor = new ClassLoaderResourceAccessor()
        database = DatabaseFactory.getInstance().openDatabase(url, "sa", "",
                null, null, null, null, accessor)
        liquibase = new Liquibase("liquibase/change/change-execution.xml", accessor, database)
    }

    def cleanup() {
        try { liquibase?.close() } catch (Exception ignored) {}
        try { database?.close() } catch (Exception ignored) {}
    }

    def "real changelog executes default value, type change, view, sequence and rename"() {
        when:
        liquibase.update(new Contexts(), new LabelExpression())

        then:
        tableExists("CHANGE_ACCOUNT_RENAMED")
        tableExists("ACTIVE_CHANGE")
        columnType("CHANGE_ACCOUNT_RENAMED", "NAME").contains("CHARACTER VARYING")
        columnLength("CHANGE_ACCOUNT_RENAMED", "NAME") == "100"
        sequenceExists("CHANGE_SEQ")
    }

    def "rollback reverts the applied changes"() {
        given:
        liquibase.update(new Contexts(), new LabelExpression())
        assert tableExists("CHANGE_ACCOUNT_RENAMED")

        when:
        liquibase.rollback(1, new Contexts(), new LabelExpression())

        then:
        !tableExists("CHANGE_ACCOUNT_RENAMED")
        tableExists("CHANGE_ACCOUNT")
    }

    def "addDefaultValue applies a database default through a real changelog"() {
        given:
        def accessor = new ClassLoaderResourceAccessor()
        def defaultLiquibase = new Liquibase("liquibase/change/default-execution.xml", accessor, database)

        when:
        defaultLiquibase.update(new Contexts(), new LabelExpression())

        then:
        columnDefault("DEFAULT_TABLE", "STATUS").contains("unknown")

        cleanup:
        defaultLiquibase.close()
    }

    private boolean tableExists(String name) {
        queryInt("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='PUBLIC' AND TABLE_NAME='" + name + "'") > 0
    }

    private boolean sequenceExists(String name) {
        queryInt("SELECT COUNT(*) FROM INFORMATION_SCHEMA.SEQUENCES WHERE SEQUENCE_NAME='" + name + "'") > 0
    }

    private String columnType(String table, String column) {
        def conn = DriverManager.getConnection(url, "sa", "")
        try (Statement s = conn.createStatement();
             ResultSet r = s.executeQuery("SELECT DATA_TYPE FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME='" + table + "' AND COLUMN_NAME='" + column + "'")) {
            r.next()
            return r.getString(1)
        } finally {
            conn.close()
        }
    }

    private String columnDefault(String table, String column) {
        def conn = DriverManager.getConnection(url, "sa", "")
        try (Statement s = conn.createStatement();
             ResultSet r = s.executeQuery("SELECT COLUMN_DEFAULT FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME='" + table + "' AND COLUMN_NAME='" + column + "'")) {
            r.next()
            return String.valueOf(r.getString(1))
        } finally {
            conn.close()
        }
    }

    private String columnLength(String table, String column) {
        def conn = DriverManager.getConnection(url, "sa", "")
        try (Statement s = conn.createStatement();
             ResultSet r = s.executeQuery("SELECT CHARACTER_MAXIMUM_LENGTH FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME='" + table + "' AND COLUMN_NAME='" + column + "'")) {
            r.next()
            return String.valueOf(r.getString(1))
        } finally {
            conn.close()
        }
    }

    private int queryInt(String sql) {
        def conn = DriverManager.getConnection(url, "sa", "")
        try (Statement s = conn.createStatement(); ResultSet r = s.executeQuery(sql)) {
            r.next()
            return r.getInt(1)
        } finally {
            conn.close()
        }
    }
}
