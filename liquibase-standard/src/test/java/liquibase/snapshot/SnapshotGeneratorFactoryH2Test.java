package liquibase.snapshot;

import liquibase.database.Database;
import liquibase.database.core.H2Database;
import liquibase.database.jvm.JdbcConnection;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checking whether the Liquibase tables exist in a brand new H2 database must not probe with a
 * SELECT against the missing table: H2 logs the resulting exception to a {@code .trace.db} file
 * next to the database file, which looks like an error to end users.
 */
public class SnapshotGeneratorFactoryH2Test {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void checkingForLiquibaseTablesInNewH2DatabaseCreatesNoTraceFile() throws Exception {
        File databaseFile = new File(temporaryFolder.getRoot(), "newdb");
        String url = "jdbc:h2:file:" + databaseFile.getAbsolutePath();

        try (Connection connection = DriverManager.getConnection(url, "sa", "")) {
            Database database = new H2Database();
            database.setConnection(new JdbcConnection(connection));

            assertThat(SnapshotGeneratorFactory.getInstance().hasDatabaseChangeLogLockTable(database)).isFalse();
            assertThat(SnapshotGeneratorFactory.getInstance().hasDatabaseChangeLogTable(database)).isFalse();

            try (Statement statement = connection.createStatement()) {
                statement.execute("CREATE TABLE DATABASECHANGELOGLOCK (ID INT NOT NULL)");
                statement.execute("CREATE TABLE DATABASECHANGELOG (ID VARCHAR(255) NOT NULL)");
            }

            assertThat(SnapshotGeneratorFactory.getInstance().hasDatabaseChangeLogLockTable(database)).isTrue();
            assertThat(SnapshotGeneratorFactory.getInstance().hasDatabaseChangeLogTable(database)).isTrue();
        }

        assertThat(new File(temporaryFolder.getRoot(), "newdb.trace.db")).doesNotExist();
    }
}
