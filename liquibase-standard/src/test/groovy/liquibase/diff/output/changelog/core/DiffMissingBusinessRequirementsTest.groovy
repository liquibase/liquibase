package liquibase.diff.output.changelog.core

import liquibase.change.Change
import liquibase.change.core.AddColumnChange
import liquibase.change.core.DropColumnChange
import liquibase.change.core.CreateTableChange
import liquibase.change.core.DropTableChange
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.diff.DiffGeneratorFactory
import liquibase.diff.DiffResult
import liquibase.diff.compare.CompareControl
import liquibase.diff.output.DiffOutputControl
import liquibase.diff.output.changelog.DiffToChangeLog
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification

import java.sql.Connection
import java.sql.DriverManager
import java.sql.Statement

class DiffMissingBusinessRequirementsTest extends Specification {

    private Database source
    private Database target
    private ClassLoaderResourceAccessor accessor

    def setup() {
        accessor = new ClassLoaderResourceAccessor()
        source = open("source")
        target = open("target")
        ddl(source, "CREATE TABLE SHARED (id INT)")
        ddl(source, "CREATE TABLE SOURCE_ONLY (id INT, name VARCHAR(50))")
        ddl(target, "CREATE TABLE SHARED (id INT, name VARCHAR(50))")
        ddl(target, "CREATE TABLE TARGET_ONLY (id INT)")
    }

    def cleanup() {
        try { source?.close() } catch (Exception ignored) {}
        try { target?.close() } catch (Exception ignored) {}
    }

    private Database open(String name) {
        def url = "jdbc:h2:mem:diff-${name}-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        return DatabaseFactory.getInstance().openDatabase(url, "sa", "", null, null, null, null, accessor)
    }

    private void ddl(Database database, String sql) {
        def url = database.connection.URL
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute(sql)
        }
    }

    def "diff generates missing table, missing column and drop table changes"() {
        when:
        DiffResult diff = DiffGeneratorFactory.getInstance().compare(source, target, CompareControl.STANDARD)
        DiffToChangeLog generator = new DiffToChangeLog(diff, new DiffOutputControl())
        List<Change> changes = generator.generateChangeSets().collectMany { it.changes }

        then:
        changes.any { it instanceof CreateTableChange && it.tableName.equalsIgnoreCase("SOURCE_ONLY") }
        changes.any { it instanceof DropColumnChange && it.tableName.equalsIgnoreCase("SHARED") }
        changes.any { it instanceof DropTableChange && it.tableName.equalsIgnoreCase("TARGET_ONLY") }
    }
}
