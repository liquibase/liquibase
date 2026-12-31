package liquibase.database.core;

import liquibase.GlobalConfiguration;
import liquibase.changelog.column.LiquibaseColumn;
import liquibase.database.AbstractJdbcDatabaseTest;
import liquibase.database.Database;
import liquibase.database.DatabaseConnection;
import liquibase.database.ObjectQuotingStrategy;
import liquibase.exception.DatabaseException;
import liquibase.structure.DatabaseObject;
import liquibase.structure.core.Catalog;
import liquibase.structure.core.Schema;
import liquibase.structure.core.Table;
import liquibase.structure.core.View;
import liquibase.util.StringUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.stream.Stream;

/**
 * Tests for {@link PostgresDatabase}
 */
public class PostgresDatabaseTest extends AbstractJdbcDatabaseTest {

    public PostgresDatabaseTest() throws Exception {
        super(new PostgresDatabase());
    }

    @Override
    protected String getProductNameString() {
        return "PostgreSQL";
    }

    @Override
    @Test
    public void supportsInitiallyDeferrableColumns() {
        assertTrue(getDatabase().supportsInitiallyDeferrableColumns());
    }

    @Test
    public void postgresFamilyCapabilities() {
        // Real PostgreSQL opts in to every Postgres-family capability (INT-2139).
        PostgresDatabase database = new PostgresDatabase();
        assertTrue(database.supportsEnumTypeSnapshot());
        assertTrue(database.supportsCompositeTypeSnapshot());
        assertTrue(database.supportsCheckConstraintSnapshot());
        assertTrue(database.supportsStoredLogicSnapshot());
    }

    @Override
    @Test
    public void getCurrentDateTimeFunction() {
        assertEquals("NOW()", getDatabase().getCurrentDateTimeFunction());
    }

    @Test
    public void testDropDatabaseObjects() throws Exception {
        ; //TODO: test has troubles, fix later
    }

    @Test
    public void testCheckDatabaseChangeLogTable() throws Exception {
        ; //TODO: test has troubles, fix later
    }

    @Test
    public void testGetDefaultDriver() throws DatabaseException {
        try (Database database = new PostgresDatabase()) {
            assertEquals("org.postgresql.Driver", database.getDefaultDriver("jdbc:postgresql://localhost/liquibase"));

            assertNull(database.getDefaultDriver("jdbc:db2://localhost;databaseName=liquibase"));
        } catch (final DatabaseException e) {
            throw e;
        }
    }

    @Override
    @Test
    public void escapeTableName_noSchema() {
        Database database = getDatabase();
        assertEquals("\"tableName\"", database.escapeTableName(null, null, "tableName"));
        assertEquals("tbl", database.escapeTableName(null, null, "tbl"));
    }

    @Test
    public void escapeTableName_reservedWord() {
        Database database = getDatabase();
        assertEquals("\"user\"", database.escapeTableName(null, null, "user"));
    }

    @Override
    @Test
    public void escapeTableName_withSchema() {
        Database database = getDatabase();
        assertEquals("\"schemaName\".\"tableName\"", database.escapeTableName("catalogName", "schemaName", "tableName"));
    }

    @Test
    public void escapeTableName_reservedWordOnly() {
        Database database = getDatabase();
        database.setObjectQuotingStrategy(ObjectQuotingStrategy.QUOTE_ONLY_RESERVED_WORDS);
        assertEquals("\"user\"", database.escapeTableName(null, null, "user"));
        assertEquals("tableName", database.escapeTableName(null, null, "tableName"));
    }

    @Test
    public void escapeTableName_all() {
        Database database = getDatabase();
        database.setObjectQuotingStrategy(ObjectQuotingStrategy.QUOTE_ALL_OBJECTS);
        assertEquals("\"tbl\"", database.escapeTableName(null, null, "tbl"));
        assertEquals("\"user\"", database.escapeTableName(null, null, "user"));
    }

    @Test
    public void testIfEscapeLogicNotImpactOnChangeLog() {
        PostgresDatabase database = (PostgresDatabase) getDatabase();
        database.setObjectQuotingStrategy(ObjectQuotingStrategy.QUOTE_ALL_OBJECTS);

        final String COLUMN_AUTHOR = "AUTHOR"; //one column from changeLog table should be enough for test

        String result = database.escapeObjectName(COLUMN_AUTHOR, LiquibaseColumn.class);
        assertEquals(COLUMN_AUTHOR, result);
    }

    @Override
    @Test
    public void test_escapeObjectName() {
        String tableName = database.escapeObjectName("My Table  ", Table.class);
        assertTrue(tableName.matches("[\\[\\\"`]?My Table  [\\]\\\"`]?"));

        tableName = database.escapeObjectName("MyTable", Table.class);
        assertEquals("\"MyTable\"", tableName);

        tableName = database.escapeObjectName("My Table", Table.class);
        assertTrue(tableName.matches("[\\[\\\"`]?My Table[\\]\\\"`]?"));
    }

    @Test
    public void escapeObjectName_quotesNamesWithLineBreaks() {
        assertEquals("mytable", database.escapeObjectName("mytable", Table.class));
        assertEquals("\"my table\"", database.escapeObjectName("my table", Table.class));
        assertEquals("\"my\ntable\"", database.escapeObjectName("my\ntable", Table.class));
        assertEquals("\"my\ntable\nname\"", database.escapeObjectName("my\ntable\nname", Table.class));
        assertEquals("\"my\r\ntable\r\nname\"", database.escapeObjectName("my\r\ntable\r\nname", Table.class));
    }

    @Test
    public void test_getConcatSql() {
        assertEquals("", database.getConcatSql());
        assertEquals("foo", database.getConcatSql("foo"));
        assertEquals("foo || bar", database.getConcatSql("foo", "bar"));
        assertEquals("one || two || | three", database.getConcatSql("one", "two", "| three"));
    }

    @Test
    public void generatePrimaryKeyName_tableSizeNameLessThan63Bytes_nameIsBuiltCorrectly() {
        final String tableName = "name";
        final String expectedPrimaryKeyName = "name_pkey";

        assertPrimaryKeyName(expectedPrimaryKeyName, this.database.generatePrimaryKeyName(tableName));
    }

    @Test
    public void generatePrimaryKeyName_tableSizeNameMoreThan63Bytes_nameIsBuiltCorrectly() {
        final String tableName = "name_" + StringUtil.repeat("_", 100);
        final String expectedPrimaryKeyName = "name______________________________________________________pkey";

        assertPrimaryKeyName(expectedPrimaryKeyName, this.database.generatePrimaryKeyName(tableName));
    }

    @Test
    public void generatePrimaryKeyName_tableSizeNameLessThan63BytesAndNonASCIISymbols_nameIsBuiltCorrectly() {
        final String nameWith15NonAsciiSymbols = "name_" + StringUtil.repeat("\u03A9", 15);
        final String expectedPrimaryKeyName = "name_" + StringUtil.repeat("\u03A9", 15) + "_pkey";

        assertPrimaryKeyName(expectedPrimaryKeyName, this.database.generatePrimaryKeyName(nameWith15NonAsciiSymbols));
    }

    @Test
    void rollbackUsesEscapedSchemaName() {
        PostgresDatabase database = new PostgresDatabase();
        database.setObjectQuotingStrategy(ObjectQuotingStrategy.QUOTE_ALL_OBJECTS);
        database.setDefaultSchemaName("4b5d63f449304c05a291c4c27136ebb5");

        String escaped = database.escapeObjectName(
                database.getDefaultSchemaName(),
                Schema.class
        );

        assertEquals(
                "\"4b5d63f449304c05a291c4c27136ebb5\"",
                escaped
        );
    }

    /**
     * A catalog is the database name reported by the connection, and pgjdbc 42.7.5+ matches it
     * exactly when it is passed to {@code DatabaseMetaData}, so its case must never be altered.
     */
    @ParameterizedTest
    @EnumSource(ObjectQuotingStrategy.class)
    void correctObjectName_catalogCaseIsPreserved(ObjectQuotingStrategy strategy) {
        PostgresDatabase database = new PostgresDatabase();
        database.setObjectQuotingStrategy(strategy);

        assertEquals("MyDB", database.correctObjectName("MyDB", Catalog.class));
        assertEquals("MYDB", database.correctObjectName("MYDB", Catalog.class));
        assertEquals("mydb", database.correctObjectName("mydb", Catalog.class));
        assertNull(database.correctObjectName(null, Catalog.class));
    }

    @Test
    void setDefaultCatalogName_isIgnored() {
        PostgresDatabase database = new PostgresDatabase();

        database.setDefaultCatalogName("MYDB");

        assertNull(database.getDefaultCatalogName());
    }

    @Test
    void setDefaultCatalogName_connectionCatalogIsUsedInstead() throws Exception {
        // a configured catalog with the wrong case must not hide the real database name reported by the connection
        DatabaseConnection connection = mock(DatabaseConnection.class);
        when(connection.getCatalog()).thenReturn("mydb");
        PostgresDatabase database = new PostgresDatabase();
        database.setConnection(connection);

        database.setDefaultCatalogName("MYDB");

        assertEquals("mydb", database.getDefaultCatalogName());
    }

//    @Test
//    public void generatePrimaryKeyName_tableSizeNameMoreThan63BytesAndNonASCIISymbols_nameIsBuiltCorrectly() {
//        final String nameWith100NonAsciiSymbols = "name_" + StringUtil.repeat("\u03A9", 100);
//        final String expectedPrimaryKeyName = "name_" + StringUtil.repeat("\u03A9", 26) + "_pkey";
//
//        assertPrimaryKeyName(expectedPrimaryKeyName, this.database.generatePrimaryKeyName(nameWith100NonAsciiSymbols));
//    }

    private void assertPrimaryKeyName(String expected, String actual) {
        assertTrue(expected.getBytes(GlobalConfiguration.FILE_ENCODING.getCurrentValue()).length <= PostgresDatabase.PGSQL_PK_BYTES_LIMIT);
        assert expected.equals(actual) : "Invalid " + actual + " vs expected " + expected;
    }

    @ParameterizedTest
    @MethodSource("dbOjectsProvider")
    void testIsSystemObject(DatabaseObject example, boolean expected) {
        assertEquals(expected, database.isSystemObject(example));
    }

    private static Stream<Arguments> dbOjectsProvider() {
        return Stream.of(
            Arguments.of(new Table("some_catalog_name", "pg_catalog", "some_table"), true),
            Arguments.of(new Table("some_catalog_name", "pg_toast", "some_table"), true),
            Arguments.of(new Table("some_catalog_name", "some_schema", "some_table"), false),
            Arguments.of(new View("some_catalog_name", "some_schema", "pg_stat_statements"), true),
            Arguments.of(new View("some_catalog_name", "some_schema", "pg_stat_statements_info"), true),
            Arguments.of(new View("some_catalog_name", "some_schema", "some_view"), false)
        );
    }
}
