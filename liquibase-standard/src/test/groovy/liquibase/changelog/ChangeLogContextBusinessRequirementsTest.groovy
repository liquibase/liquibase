package liquibase.changelog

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

class ChangeLogContextBusinessRequirementsTest extends Specification {

    private Database database
    private String url
    private Liquibase liquibase

    def setup() {
        url = "jdbc:h2:mem:changelog-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        def accessor = new ClassLoaderResourceAccessor()
        database = DatabaseFactory.getInstance().openDatabase(url, "sa", "",
                null, null, null, null, accessor)
        liquibase = new Liquibase("liquibase/changelog/changelog-business.xml", accessor, database)
    }

    def cleanup() {
        try { liquibase?.close() } catch (Exception ignored) {}
        try { database?.close() } catch (Exception ignored) {}
    }

    private boolean tableExists(String name) {
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='PUBLIC' AND TABLE_NAME='" + name + "'")) {
            r.next()
            return r.getInt(1) > 0
        }
    }

    def "context and label filters select matching changesets only"() {
        when:
        liquibase.update(new Contexts("test"), new LabelExpression("v1"))

        then:
        tableExists("TEST_TABLE")
        !tableExists("PROD_TABLE")
        tableExists("ALWAYS_TABLE")
    }

    def "prod context selects the prod changeset"() {
        when:
        liquibase.update(new Contexts("prod"), new LabelExpression("v2"))

        then:
        !tableExists("TEST_TABLE")
        tableExists("PROD_TABLE")
        tableExists("ALWAYS_TABLE")
    }

    def "rollback removes the most recent applied changeset"() {
        given:
        liquibase.update(new Contexts("test"), new LabelExpression("v1"))
        assert tableExists("ALWAYS_TABLE")

        when:
        liquibase.rollback(1, new Contexts("test"), new LabelExpression())

        then:
        !tableExists("ALWAYS_TABLE")
        tableExists("TEST_TABLE")
    }
}
