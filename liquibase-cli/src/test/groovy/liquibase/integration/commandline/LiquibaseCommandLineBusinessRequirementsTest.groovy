package liquibase.integration.commandline

import spock.lang.Specification

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement

class LiquibaseCommandLineBusinessRequirementsTest extends Specification {

    private String url

    def setup() {
        url = "jdbc:h2:mem:cli-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
    }

    private int execute(String... args) {
        return new LiquibaseCommandLine().execute(args)
    }

    def "update applies the changelog"() {
        when:
        def update = execute("update", "--show-summary=OFF", "--url=$url".toString(), "--username=sa", "--password=", "--changeLogFile=changelog.xml")

        then:
        update == 0
        tableExists("EXAMPLE_123A")
    }

    def "list-locks and release-locks operate on a clean database"() {
        when:
        def listLocks = execute("list-locks", "--url=$url".toString())
        def releaseLocks = execute("release-locks", "--url=$url".toString())

        then:
        listLocks == 0
        releaseLocks == 0
    }

    def "version and help options are available"() {
        when:
        def version = execute("--version")
        def help = execute("--help")

        then:
        version == 0
        help == 0
    }

    def "unknown command returns a non-zero exit code"() {
        when:
        def result = execute("not-a-command")

        then:
        result != 0
    }

    private boolean tableExists(String name) {
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='PUBLIC' AND TABLE_NAME='" + name + "'")) {
            r.next()
            return r.getInt(1) > 0
        }
    }
}
