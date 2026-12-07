package liquibase;

import liquibase.database.Database;
import liquibase.database.core.H2Database;
import liquibase.database.jvm.JdbcConnection;
import liquibase.lockservice.LockServiceFactory;
import liquibase.sdk.resource.MockResourceAccessor;
import org.junit.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

public class LockTablePerSchemaOnSharedConnectionTest {

    private static final String CHANGELOG = "<databaseChangeLog xmlns=\"http://www.liquibase.org/xml/ns/dbchangelog\"\n" +
            "        xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n" +
            "        xsi:schemaLocation=\"http://www.liquibase.org/xml/ns/dbchangelog http://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd\">\n" +
            "    <changeSet id=\"1\" author=\"test\">\n" +
            "        <createTable tableName=\"example\">\n" +
            "            <column name=\"id\" type=\"integer\"/>\n" +
            "        </createTable>\n" +
            "    </changeSet>\n" +
            "</databaseChangeLog>";

    /**
     * listLocks leaves its lock service behind. An update on another schema of the same connection
     * still has to lock through a DATABASECHANGELOGLOCK of its own schema.
     */
    @Test
    public void updateLocksInItsOwnSchemaAfterListLocksOnAnotherOne() throws Exception {
        List<String> lockTables = new ArrayList<>();

        try (Connection connection = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", "")) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("CREATE SCHEMA SCHEMA1");
                statement.execute("CREATE SCHEMA SCHEMA2");
            }

            liquibaseOn(connection, "SCHEMA1").listLocks();
            liquibaseOn(connection, "SCHEMA2").update(new Contexts(), new LabelExpression());

            try (Statement statement = connection.createStatement();
                 ResultSet tables = statement.executeQuery("SELECT TABLE_SCHEMA FROM INFORMATION_SCHEMA.TABLES " +
                         "WHERE TABLE_NAME = 'DATABASECHANGELOGLOCK' ORDER BY TABLE_SCHEMA")) {
                while (tables.next()) {
                    lockTables.add(tables.getString(1));
                }
            }
        }

        assertThat(lockTables).isEqualTo(Arrays.asList("SCHEMA1", "SCHEMA2"));
    }

    /**
     * A liquibase schema written in another case names the same DATABASECHANGELOGLOCK as the default
     * schema, so an update on the same connection shares the lock already held there.
     */
    @Test
    public void updateSharesTheLockOfASchemaNamedInAnotherCase() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", "")) {
            Database lowerCase = new H2Database();
            lowerCase.setConnection(new JdbcConnection(connection));
            lowerCase.setLiquibaseSchemaName("public");
            LockServiceFactory.getInstance().getLockService(lowerCase).waitForLock();
            try {
                Database defaultSchema = new H2Database();
                defaultSchema.setConnection(new JdbcConnection(connection));
                MockResourceAccessor resources = new MockResourceAccessor();
                resources.setContent("changelog.xml", CHANGELOG);
                Scope.child(GlobalConfiguration.CHANGELOGLOCK_WAIT_TIME.getKey(), 0L, () ->
                        new Liquibase("changelog.xml", resources, defaultSchema).update(new Contexts(), new LabelExpression()));
            } finally {
                LockServiceFactory.getInstance().resetDatabase(lowerCase);
            }
        }
    }

    private Liquibase liquibaseOn(Connection connection, String schema) throws Exception {
        connection.setSchema(schema);
        Database database = new H2Database();
        database.setConnection(new JdbcConnection(connection));
        database.setDefaultSchemaName(schema);
        database.setLiquibaseSchemaName(schema);
        MockResourceAccessor resources = new MockResourceAccessor();
        resources.setContent("changelog.xml", CHANGELOG);
        return new Liquibase("changelog.xml", resources, database);
    }
}
