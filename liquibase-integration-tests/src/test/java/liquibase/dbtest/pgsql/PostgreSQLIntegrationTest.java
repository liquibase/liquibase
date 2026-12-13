package liquibase.dbtest.pgsql;

import liquibase.CatalogAndSchema;
import liquibase.Contexts;
import liquibase.Liquibase;
import liquibase.Scope;
import liquibase.change.Change;
import liquibase.change.core.AddPrimaryKeyChange;
import liquibase.change.core.CreateIndexChange;
import liquibase.change.core.CreateTableChange;
import liquibase.changelog.ChangeSet;
import liquibase.command.CommandResults;
import liquibase.command.CommandScope;
import liquibase.command.core.GenerateChangelogCommandStep;
import liquibase.command.core.StatusCommandStep;
import liquibase.command.core.helpers.DatabaseChangelogCommandStep;
import liquibase.command.core.helpers.DbUrlConnectionArgumentsCommandStep;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.ObjectQuotingStrategy;
import liquibase.database.jvm.JdbcConnection;
import liquibase.dbtest.AbstractIntegrationTest;
import liquibase.diff.DiffGeneratorFactory;
import liquibase.diff.DiffResult;
import liquibase.diff.compare.CompareControl;
import liquibase.diff.output.DiffOutputControl;
import liquibase.diff.output.changelog.DiffToChangeLog;
import liquibase.exception.CommandExecutionException;
import liquibase.exception.LiquibaseException;
import liquibase.exception.ValidationFailedException;
import liquibase.executor.ExecutorService;
import liquibase.extension.testing.testsystem.DatabaseTestSystem;
import liquibase.logging.mdc.customobjects.SimpleStatus;
import liquibase.snapshot.DatabaseSnapshot;
import liquibase.snapshot.SnapshotControl;
import liquibase.snapshot.SnapshotGeneratorFactory;
import liquibase.statement.core.RawParameterizedSqlStatement;
import liquibase.structure.core.Column;
import liquibase.structure.core.Sequence;
import liquibase.structure.core.Table;
import liquibase.test.JUnitResourceAccessor;
import org.junit.Assert;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.sql.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

public class PostgreSQLIntegrationTest extends AbstractIntegrationTest {

    private String dependenciesChangeLog;
    private String blobChangeLog;
    private String sleepChangelog;
    private String rollbackEscapeChangelog;
    private String createNumericSchema;
    private static DatabaseTestSystem localTestSystem;

    public PostgreSQLIntegrationTest() throws Exception {
        super("pgsql", DatabaseFactory.getInstance().getDatabase("postgresql"));
        dependenciesChangeLog = "changelogs/pgsql/complete/testFkPkDependencies.xml";
        blobChangeLog = "changelogs/pgsql/complete/testBlob.changelog.xml";
        sleepChangelog = "changelogs/pgsql/pg_sleep.sql";
        rollbackEscapeChangelog = "changelogs/pgsql/rollback/rollback-escape.xml";
        createNumericSchema = "changelogs/pgsql/rollback/rollback-create-numeric-schema.xml";
        localTestSystem = testSystem;
    }

    @Test
    public void testStatusRunDuringUpdate() throws Exception {
        assumeNotNull(this.getDatabase());

        clearDatabase();
        Liquibase liquibase = createLiquibase(sleepChangelog);

        CommandScope commandScope = getStatusCommandScope(this.sleepChangelog);
        CommandResults statusCheckBefore = commandScope.execute();

        CompletableFuture<Boolean> updateFuture =
                CompletableFuture.supplyAsync(() -> {
                    try {
                        liquibase.update(new Contexts());
                        return true;
                    } catch (LiquibaseException e) {
                        throw new RuntimeException(e);
                    }
                });

        Thread.sleep(3000); // wait for update to start running
        CommandResults statusCheckDuring = commandScope.execute();

        assertTrue(updateFuture.get());

        CommandResults statusCheckAfter = commandScope.execute();

        assertTrue(updateFuture.isDone());

        assertEquals("undeployed", ((SimpleStatus)statusCheckBefore.getResult("status")).getMessage());
        assertEquals(1, ((SimpleStatus)statusCheckBefore.getResult("status")).getChangesetCount());
        assertEquals("undeployed", ((SimpleStatus)statusCheckDuring.getResult("status")).getMessage());
        assertEquals(1, ((SimpleStatus)statusCheckDuring.getResult("status")).getChangesetCount());
        assertEquals("up-to-date", ((SimpleStatus)statusCheckAfter.getResult("status")).getMessage());
        assertEquals(0, ((SimpleStatus)statusCheckAfter.getResult("status")).getChangesetCount());


    }

    private CommandScope getStatusCommandScope(String changelogFile) throws CommandExecutionException {
        CommandScope commandScope = new CommandScope(StatusCommandStep.COMMAND_NAME);
        commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.URL_ARG, testSystem.getConnectionUrl());
        commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.USERNAME_ARG, testSystem.getUsername());
        commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.PASSWORD_ARG, testSystem.getPassword());
        commandScope.addArgumentValue(DatabaseChangelogCommandStep.CHANGELOG_FILE_ARG, changelogFile);
        return commandScope;
    }

    @Test
    public void testDependenciesInGenerateChangeLog() throws Exception {
        assumeNotNull(this.getDatabase());

        Liquibase liquibase = createLiquibase(this.dependenciesChangeLog);
        clearDatabase();

        try {
            liquibase.update(new Contexts());
            Database database = liquibase.getDatabase();
            DiffResult diffResult = DiffGeneratorFactory.getInstance().compare(database, null, new CompareControl());
            DiffToChangeLog changeLogWriter = new DiffToChangeLog(diffResult,
                new DiffOutputControl(false, false, false, null));
            List<ChangeSet> changeSets = changeLogWriter.generateChangeSets();
            Assert.assertTrue(changeSets.size() > 0);
            ChangeSet addPrimaryKeyChangeSet =
                changeSets.stream()
                          .filter(changeSet -> changeSet.getChanges().get(0) instanceof AddPrimaryKeyChange)
                          .findFirst()
                          .orElse(null);
            Assert.assertNull(addPrimaryKeyChangeSet);
        } catch (ValidationFailedException e) {
            e.printDescriptiveError(System.out);
            throw e;
        }
    }

    @Test
    public void testBlobTypesChangeLog() throws Exception {
        assumeNotNull(this.getDatabase());
        Liquibase liquibase = createLiquibase(this.blobChangeLog);
        clearDatabase();
        try {
            liquibase.update();
            List<Map<String, ?>>  data = Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                    .queryForList(
                            new RawParameterizedSqlStatement("SELECT pg_column_size(content_bytea) as BYTEASIZE, pg_column_size(lo_get(content_oid)) as OIDSIZE FROM  public.blobtest"));
            Assert.assertNotNull(data.get(0));
            Assert.assertTrue(((Integer)data.get(0).get("BYTEASIZE")) > 0);
            Assert.assertEquals(data.get(0).get("BYTEASIZE"), data.get(0).get("OIDSIZE"));
        } catch (ValidationFailedException e) {
            e.printDescriptiveError(System.out);
            throw e;
        }
    }

    @Test
    public void testMissingDataGenerator() throws Exception {
        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                  .execute(
                          new RawParameterizedSqlStatement("CREATE TABLE \"FIRST_TABLE\" (\"ID\" INT, \"NAME\" VARCHAR(20), \"LAST_NAME\" VARCHAR(20) DEFAULT 'Snow', " +
                                                    "\"AGE\" INT DEFAULT 25, \"REGISTRATION_DATE\" date DEFAULT TO_DATE('2014-08-11', 'YYYY-MM-DD'), " +
                                                    "\"COMPVALCOL\" INT DEFAULT 1*22)"));

        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                  .execute(
                          new RawParameterizedSqlStatement("CREATE TABLE \"SECOND_TABLE\" (\"ID\" INT, \"NAME\" VARCHAR(20))"));

        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                  .execute(
                          new RawParameterizedSqlStatement("ALTER TABLE \"FIRST_TABLE\" ADD CONSTRAINT \"FIRST_TABLE_PK\" PRIMARY KEY (\"ID\")"));

        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                  .execute(
                          new RawParameterizedSqlStatement("ALTER TABLE \"SECOND_TABLE\" ADD CONSTRAINT \"FIRST_TABLE_FK\" FOREIGN KEY (\"ID\") REFERENCES \"FIRST_TABLE\"(\"ID\")"));

        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                  .execute(
                          new RawParameterizedSqlStatement("CREATE INDEX \"IDX_FIRST_TABLE\" ON \"FIRST_TABLE\"(\"NAME\")"));

        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                  .execute(
                          new RawParameterizedSqlStatement("INSERT INTO \"FIRST_TABLE\"(\"ID\", \"NAME\") VALUES (1, 'JOHN')"));
        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                  .execute(
                          new RawParameterizedSqlStatement("INSERT INTO \"FIRST_TABLE\"(\"ID\", \"NAME\", \"LAST_NAME\", \"AGE\", \"REGISTRATION_DATE\", \"COMPVALCOL\") VALUES (2, 'JEREMY', 'IRONS', 71, TO_DATE('2020-04-01', 'YYYY-MM-DD'), 2*11 )"));
        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                  .execute(
                          new RawParameterizedSqlStatement("INSERT INTO \"SECOND_TABLE\"(\"ID\", \"NAME\") VALUES (1, 'JOHN')"));
        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                  .execute(
                          new RawParameterizedSqlStatement("INSERT INTO \"SECOND_TABLE\"(\"ID\", \"NAME\") VALUES (2, 'JEREMY')"));
        DiffResult diffResult = DiffGeneratorFactory.getInstance().compare(getDatabase(), null, new CompareControl());

        DiffToChangeLog changeLogWriter =
                new DiffToChangeLog(diffResult,
                   new DiffOutputControl(false, false, false, null));
        List<ChangeSet> changeSets = changeLogWriter.generateChangeSets();
        boolean found = false;
        for (ChangeSet changeSet : changeSets) {
            List<Change> changes = changeSet.getChanges();
            for (Change change : changes) {
                if (! (change instanceof CreateTableChange)) {
                    continue;
                }
                found = ((CreateTableChange) change).getTableName().equals("FIRST_TABLE");
                if (found) {
                    break;
                }
            }
            if (found) {
                break;
            }
        }
        Assert.assertTrue("There should be a table named \"FIRST_TABLE\"", found);
    }

    @Test
    public void testCreateIndexUsingFunctions() throws Exception {
        String function = "UPPER";
        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                .execute(
                        new RawParameterizedSqlStatement("CREATE TABLE INDEX_TEST (ID INT, NAME VARCHAR(20))"));

        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                .execute(
                        new RawParameterizedSqlStatement(String.format("CREATE INDEX INDEX_TEST_IDX ON INDEX_TEST(ID, %s(NAME)) WHERE ID > 0", function)));
        DiffResult diffResult = DiffGeneratorFactory.getInstance().compare(getDatabase(), null, new CompareControl());

        DiffToChangeLog changeLogWriter =
                new DiffToChangeLog(diffResult,
                        new DiffOutputControl(false, false, false, null));
        List<ChangeSet> changeSets = changeLogWriter.generateChangeSets();
        boolean found = false;
        for (ChangeSet changeSet : changeSets) {
            List<Change> changes = changeSet.getChanges();
            for (Change change : changes) {
                if (! (change instanceof CreateIndexChange)) {
                    continue;
                }
                found = ((CreateIndexChange) change).getColumns().stream().anyMatch(c -> c.getName().toUpperCase().contains(function));
                if (found) {
                    break;
                }
            }
            if (found) {
                break;
            }
        }
        Assert.assertTrue("There should be a sequence column starting with function \"" + function + "\"", found);
    }

    @Test
    public void correctlyHandlesAutoIncrementSequences() throws Exception {
        Database database = getDatabase();
        boolean supportsIdentity = database.getDatabaseMajorVersion() > 9;

        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", database)
                .execute(
                        new RawParameterizedSqlStatement("CREATE TABLE serial_table (id serial)"));


        if (supportsIdentity) {
            Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", database)
                    .execute(
                            new RawParameterizedSqlStatement("CREATE TABLE autoinc_table (id int generated by default as identity)"));

            Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", database)
                    .execute(
                            new RawParameterizedSqlStatement("CREATE TABLE always_table (id int generated always as identity, name varchar(20))"));
            Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", database)
                    .execute(
                            new RawParameterizedSqlStatement("INSERT INTO always_table (name) VALUES ('a'), ('b')"));
        }


        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", database)
                .execute(
                        new RawParameterizedSqlStatement("CREATE TABLE owned_by_table (id int)"));

        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", database)
                .execute(
                        new RawParameterizedSqlStatement("create sequence seq_owned owned by owned_by_table.id"));

        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", database)
                .execute(
                        new RawParameterizedSqlStatement("create sequence seq_unowned"));


        SnapshotGeneratorFactory.resetAll();
        SnapshotGeneratorFactory factory = SnapshotGeneratorFactory.getInstance();
        DatabaseSnapshot snapshot = factory.createSnapshot(database.getDefaultSchema(), database, new SnapshotControl(getDatabase()));

        List<String> seenSequences = new ArrayList<>();
        for (Sequence sequence : snapshot.get(Sequence.class)) {
            seenSequences.add(sequence.getName());
        }
        Collections.sort(seenSequences);

        assertEquals(2, seenSequences.size());
        assertEquals("seq_owned", seenSequences.get(0));
        assertEquals("seq_unowned", seenSequences.get(1));

        assert snapshot.get(new Table(null, null, "serial_table")).getColumn("id").isAutoIncrement();
        assert !supportsIdentity || snapshot.get(new Table(null, null, "autoinc_table")).getColumn("id").isAutoIncrement();
        assert !snapshot.get(new Table(null, null, "owned_by_table")).getColumn("id").isAutoIncrement();

        assertNull("serial column has no generation type",
                snapshot.get(new Table(null, null, "serial_table")).getColumn("id").getAutoIncrementInformation().getGenerationType());
        if (supportsIdentity) {
            assertEquals("BY DEFAULT",
                    snapshot.get(new Table(null, null, "autoinc_table")).getColumn("id").getAutoIncrementInformation().getGenerationType());

            Column alwaysId = snapshot.get(new Table(null, null, "always_table")).getColumn("id");
            assertTrue(alwaysId.isAutoIncrement());
            assertEquals("ALWAYS", alwaysId.getAutoIncrementInformation().getGenerationType());
            // the table has 2 rows, so the next identity value is 3
            assertEquals(3, alwaysId.getAutoIncrementInformation().getStartWith().intValue());
        }

    }

    @Test
    public void testGeneratedColumn() throws Exception {
        assumeNotNull(getDatabase());
        assumeTrue(getDatabase().getDatabaseMajorVersion() >= 12);
        clearDatabase();
        String textToTest = "GENERATED ALWAYS AS (height_cm / 2.54) STORED";

        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                .execute(
                        new RawParameterizedSqlStatement(String.format("CREATE TABLE generated_test (height_cm numeric, height_stored numeric %s)", textToTest)));

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            new CommandScope(GenerateChangelogCommandStep.COMMAND_NAME)
                    .addArgumentValue(DbUrlConnectionArgumentsCommandStep.DATABASE_ARG, getDatabase())
                    .setOutput(baos)
                    .execute();

            assertTrue(baos.toString().contains(textToTest));

    }

    @Test
    public void testGeneratedClobColumn() throws Exception {
        assumeNotNull(getDatabase());
        assumeTrue(getDatabase().getDatabaseMajorVersion() >= 12);
        clearDatabase();
        String textToTest = "GENERATED ALWAYS AS ((surname || ', '::text) || forename) STORED";

        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
            .execute(new RawParameterizedSqlStatement(String.format(
                    "CREATE TABLE generated_text_test (fullname text %s, surname text, forename text)",
                    textToTest)));

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        new CommandScope(GenerateChangelogCommandStep.COMMAND_NAME)
            .addArgumentValue(DbUrlConnectionArgumentsCommandStep.DATABASE_ARG, getDatabase())
            .setOutput(baos)
            .execute();

        assertTrue(baos.toString().contains(textToTest));
    }

    @Test
    public void validateUserCanOnlyAccessTablesFromSchemasAllowedToRead() throws Exception {
        assumeNotNull(this.getDatabase());

        //Set up changelog to be deployed to have some tables in the public schema
        Liquibase liquibase = createLiquibase(completeChangeLog);
        clearDatabase();
        liquibase.setChangeLogParameter( "loginuser", testSystem.getUsername());
        liquibase.update(this.contexts);

        //Create a new table with a serial type field on a new schema for a new user to test it can only get access to the created table
        ((JdbcConnection) getDatabase().getConnection()).getUnderlyingConnection().createStatement().executeUpdate(
                "DROP SCHEMA IF EXISTS TEST_SCHEMA CASCADE;" +
                        "DROP USER IF EXISTS TEST_USER;" +
                        "CREATE SCHEMA TEST_SCHEMA;" +
                        "CREATE USER TEST_USER WITH PASSWORD '1234';" +
                        "CREATE TABLE TEST_SCHEMA.permissionDeniedTable(id serial, name varchar(50));" +
                        "GRANT ALL ON ALL TABLES IN SCHEMA public TO TEST_USER"
        );
        getDatabase().commit();

        String url = getDatabase().getConnection().getURL();
        Database newDatabase = DatabaseFactory.getInstance().openDatabase(url, "test_user", "1234", null, new JUnitResourceAccessor());
        DatabaseSnapshot snapshot = SnapshotGeneratorFactory.getInstance().createSnapshot(new CatalogAndSchema(null, "test_schema"), newDatabase, new SnapshotControl(newDatabase));

        Set<Table> tableList = snapshot.get(Table.class);

        assertEquals(1, tableList.size());
        assertEquals("permissiondeniedtable", tableList.iterator().next().getName());
    }

    @Test
    public void runYamlChangelog() throws Exception {
        if (getDatabase() == null) {
            return;
        }

        createLiquibase(completeChangeLog);
        clearDatabase();

        //run again to test changelog testing logic
        Liquibase liquibase = createLiquibase("changelogs/yaml/create.procedure.back.compatibility.changelog.yaml");
        liquibase.setChangeLogParameter("loginuser", testSystem.getUsername());

        try {
            liquibase.update(this.contexts);
        } catch (ValidationFailedException e) {
            e.printDescriptiveError(System.out);
            throw e;
        }


    }

    @Test
    public void verifyCacheIsRestartedAfterChangesHaveBeenDeployed() throws Exception {
        assumeNotNull(this.getDatabase());
        Liquibase liquibase = createLiquibase("changelogs/fast.check.changelog.test.xml");

        liquibase.update();
        // FastCheck will set flag to true in next execution
        liquibase.update();
        // All fine as expected...
        assertTableExists("DATABASECHANGELOG");
        assertTableExists("DATABASECHANGELOGLOCK");
        assertTableExists("DUMMY_TABLE");

        //external database cleanup
        dropTablesOutsidefastCheck();

        // FastCheck should have been reset so it will be able to detect the missing tables
        liquibase.update();

        assertTableExists("DATABASECHANGELOG");
        assertTableExists("DATABASECHANGELOGLOCK");
        assertTableExists("DUMMY_TABLE");
    }

    private void assertTableExists(String tableName) throws SQLException {
        Connection connection = testSystem.getConnection();
        DatabaseMetaData dbm = connection.getMetaData();
        String catalog = connection.getCatalog();
        try (ResultSet tables = dbm.getTables(catalog.toLowerCase(), null, tableName.toLowerCase(), null)) {
            assertTrue("Table " + tableName + " not found, but should be.", tables.isBeforeFirst());
        }
    }

    private void assertTableNotExists(String tableName) throws SQLException {
        Connection connection = testSystem.getConnection();
        DatabaseMetaData dbm = connection.getMetaData();
        String catalog = connection.getCatalog();
        try (ResultSet tables = dbm.getTables(catalog.toLowerCase(), null, tableName.toLowerCase(), null)) {
            assertFalse("Table " + tableName + " should not be found, but is found.", tables.isBeforeFirst());
        }
    }

    private void dropTablesOutsidefastCheck() throws SQLException {
        Connection connection = testSystem.getConnection();
        try (Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE IF EXISTS public.DATABASECHANGELOG");
            statement.execute("DROP TABLE IF EXISTS public.DATABASECHANGELOGLOCK");
            statement.execute("DROP TABLE IF EXISTS public.DUMMY_TABLE");
        }
    }

    @Test
    public void testSnapshotIndexSnapshotsIndexFunction() throws Exception {
        String using = "GIN";
        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                .execute(new RawParameterizedSqlStatement("CREATE TABLE GIN_TEST (ID INT, DETAILS JSONB)"));

        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                .execute(new RawParameterizedSqlStatement(String.format("CREATE INDEX DETAILS_IDX ON GIN_TEST USING %s(DETAILS)", using)));
        DiffResult diffResult = DiffGeneratorFactory.getInstance().compare(getDatabase(), null, new CompareControl());

        DiffToChangeLog changeLogWriter = new DiffToChangeLog(diffResult,
                        new DiffOutputControl(false, false, false, null));
        List<ChangeSet> changeSets = changeLogWriter.generateChangeSets();
        boolean found = false;
        for (ChangeSet changeSet : changeSets) {
            List<Change> changes = changeSet.getChanges();
            for (Change change : changes) {
                if (! (change instanceof CreateIndexChange)) {
                    continue;
                }
                found = ((CreateIndexChange) change).getUsing().equalsIgnoreCase(using);
                if (found) {
                    break;
                }
            }
            if (found) {
                break;
            }
        }
        Assert.assertTrue("Using index function should be \"" + using + "\"", found);
    }

    /**
     * Regression test for #6885: diff-changelog and generate-changelog now capture the
     * PARTITION BY clause for declaratively-partitioned PostgreSQL tables. Pre-fix, this
     * test would have asserted false (the CreateTableChange would have no partitionBy
     * attribute and the parent table would have been emitted as a plain heap table).
     */
    @Test
    public void testSnapshotPartitionedTableCapturesPartitionBy() throws Exception {
        assumeNotNull(this.getDatabase());
        // Declarative partitioning syntax (PARTITION BY) requires PostgreSQL 10+.
        // Matches the version-guard pattern used elsewhere in this file. Suggested by CodeRabbit on PR #7759.
        assumeTrue(getDatabase().getDatabaseMajorVersion() >= 10);
        Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                .execute(new RawParameterizedSqlStatement(
                        "CREATE TABLE part_test (id BIGINT, sold_at DATE NOT NULL) PARTITION BY RANGE (sold_at)"));
        try {
            DiffResult diffResult = DiffGeneratorFactory.getInstance().compare(getDatabase(), null, new CompareControl());
            DiffToChangeLog changeLogWriter = new DiffToChangeLog(diffResult,
                    new DiffOutputControl(false, false, false, null));
            List<ChangeSet> changeSets = changeLogWriter.generateChangeSets();

            String capturedPartitionBy = null;
            for (ChangeSet changeSet : changeSets) {
                for (Change change : changeSet.getChanges()) {
                    if (!(change instanceof CreateTableChange)) {
                        continue;
                    }
                    CreateTableChange ctc = (CreateTableChange) change;
                    if ("part_test".equalsIgnoreCase(ctc.getTableName())) {
                        capturedPartitionBy = ctc.getPartitionBy();
                        break;
                    }
                }
                if (capturedPartitionBy != null) {
                    break;
                }
            }

            Assert.assertNotNull("CreateTableChange for the partitioned table 'part_test' should carry a partitionBy attribute",
                    capturedPartitionBy);
            // pg_get_partkeydef typically returns lowercase "range (sold_at)" but exact case is version-dependent.
            // We assert on the meaningful tokens (RANGE strategy + sold_at column) case-insensitively rather than on the literal string.
            String normalized = capturedPartitionBy.toUpperCase();
            Assert.assertTrue("partitionBy should mention the RANGE strategy; got: " + capturedPartitionBy,
                    normalized.contains("RANGE"));
            Assert.assertTrue("partitionBy should reference the sold_at key column; got: " + capturedPartitionBy,
                    normalized.contains("SOLD_AT"));
        } finally {
            Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", getDatabase())
                    .execute(new RawParameterizedSqlStatement("DROP TABLE IF EXISTS part_test"));
        }
    }

    @Test
    public void rollbackRestoresSearchPathForNumericSchema() throws Exception {
        final String numericSchema = "4b5d63f449304c05a291c4c27136ebb5";
        assumeNotNull(this.getDatabase());
        this.setObjectQuotingStrategy(ObjectQuotingStrategy.QUOTE_ALL_OBJECTS);
        Liquibase liquibase = createLiquibase(createNumericSchema);
        liquibase.update("");
        this.setDefaultSchemaName(numericSchema);

        liquibase = createLiquibase(rollbackEscapeChangelog);

        liquibase.update("");
        assertTableExists("small_table");

        liquibase.rollback(1, "");

        assertTableExists("databasechangelog");
        assertTableExists("databasechangeloglock");
        assertTableNotExists("small_table");
        clearDatabase();
    }

}