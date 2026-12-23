package liquibase;

import liquibase.database.Database;
import liquibase.database.core.H2Database;
import liquibase.database.jvm.JdbcConnection;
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

public class UpdateSchemasOnSharedConnectionTest {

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
     * Each schema keeps its own DATABASECHANGELOG, so updating one schema after another through the same
     * connection has to run the changeset in every one of them.
     */
    @Test
    public void updateRunsInEverySchemaOfTheSameConnection() throws Exception {
        List<String> schemas = Arrays.asList("SCHEMA1", "SCHEMA2");
        List<String> updated = new ArrayList<>();

        try (Connection connection = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", "")) {
            try (Statement statement = connection.createStatement()) {
                for (String schema : schemas) {
                    statement.execute("CREATE SCHEMA " + schema);
                }
            }

            for (String schema : schemas) {
                connection.setSchema(schema);
                Database database = new H2Database();
                database.setConnection(new JdbcConnection(connection));
                database.setDefaultSchemaName(schema);
                database.setLiquibaseSchemaName(schema);
                MockResourceAccessor resources = new MockResourceAccessor();
                resources.setContent("changelog.xml", CHANGELOG);

                new Liquibase("changelog.xml", resources, database).update(new Contexts(), new LabelExpression());
            }

            try (Statement statement = connection.createStatement();
                 ResultSet tables = statement.executeQuery(
                         "SELECT TABLE_SCHEMA FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'EXAMPLE' ORDER BY TABLE_SCHEMA")) {
                while (tables.next()) {
                    updated.add(tables.getString(1));
                }
            }
        }

        assertThat(updated).isEqualTo(schemas);
    }
}
