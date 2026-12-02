package liquibase.database.core;

import liquibase.database.AbstractJdbcDatabaseTest;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.exception.DatabaseException;
import liquibase.sql.visitor.SqlVisitor;
import liquibase.structure.DatabaseObject;
import liquibase.structure.core.Table;
import liquibase.structure.core.View;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link MSSQLDatabase}
 */
public class MSSQLDatabaseTest extends AbstractJdbcDatabaseTest {

    public MSSQLDatabaseTest() throws Exception {
        super(new MSSQLDatabase());
    }

    @Override
    protected String getProductNameString() {
        return "Microsoft SQL Server";
    }

    @Override
    @Test
    public void supportsInitiallyDeferrableColumns() {
        assertFalse(getDatabase().supportsInitiallyDeferrableColumns());
    }

    @Override
    @Test
    public void getCurrentDateTimeFunction() {
        assertEquals("GETDATE()", getDatabase().getCurrentDateTimeFunction());
    }

    @Test
    public void getDefaultDriver() throws DatabaseException {
        try (Database database = new MSSQLDatabase()) {
            assertEquals("com.microsoft.sqlserver.jdbc.SQLServerDriver", database.getDefaultDriver("jdbc:sqlserver://localhost;databaseName=liquibase"));

            assertNull(database.getDefaultDriver("jdbc:oracle:thin://localhost;databaseName=liquibase"));
        } catch (final DatabaseException e) {
            throw e;
        }
    }

    @Override
    @Test
    public void escapeTableName_noSchema() throws DatabaseException {
        try (Database database = new MSSQLDatabase()) {
            assertEquals("tableName", database.escapeTableName(null, null, "tableName"));
            assertEquals("[tableName€]", database.escapeTableName(null, null, "tableName€"));
        } catch (final DatabaseException e) {
            throw e;
        }
    }

    @Override
    @Test
    public void escapeTableName_withSchema() throws DatabaseException {
        try (Database database = new MSSQLDatabase()) {
            assertEquals("catalogName.schemaName.tableName", database.escapeTableName("catalogName", "schemaName", "tableName"));
            assertEquals("[catalogName€].[schemaName€].[tableName€]", database.escapeTableName("catalogName€", "schemaName€", "tableName€"));
        } catch (final DatabaseException e) {
            throw e;
        }
    }

    private Database createOfflineDatabase(String url) throws Exception {
        return DatabaseFactory.getInstance().openDatabase(url, null, null, null, null);
    }

    @Test
    public void setDefaultSchemaName() throws Exception {
        //
        // No exception should be thrown by call to setDefaultSchemaName
        //
        final Database database = createOfflineDatabase("offline:mssql");
        database.setDefaultSchemaName("MySchema");
    }

    @Test
    public void isUnmodifiable() throws Exception {
        final Database database = createOfflineDatabase("offline:mssql");
        assertTrue(database instanceof MSSQLDatabase);
        final MSSQLDatabase mssqlDatabase = (MSSQLDatabase) database;
        assertTrue(mssqlDatabase.dataTypeIsNotModifiable("datetime"));
    }

//    @Test
//    public void changeDefaultSchemaToAllowedValue() throws Exception {
//        Database database = new MSSQLDatabase();
//        Database dbSpy = PowerMockito.spy(database);
//        when(dbSpy, method(MSSQLDatabase.class, "getConnectionSchemaName", null)).withNoArguments().thenReturn
//            ("myschema");
//        assertNull(dbSpy.getDefaultSchemaName());
//
//        dbSpy.setDefaultSchemaName("myschema");
//        assertEquals("myschema", dbSpy.getDefaultSchemaName());
//    }
//
//    @Test
//    public void changeDefaultSchemaToNull() throws Exception {
//        Database database = new MSSQLDatabase();
//        Database dbSpy = PowerMockito.spy(database);
//        when(dbSpy, method(MSSQLDatabase.class, "getConnectionSchemaName", null)).withNoArguments().thenReturn
//            ("myschema");
//        assertNull(dbSpy.getDefaultSchemaName());
//
//        dbSpy.setDefaultSchemaName(null);
//        assertNull("Changing the default schema to null should be successful.", dbSpy.getDefaultSchemaName());
//    }
//
//    @Test(expected = RuntimeException.class)
//    public void changeDefaultSchemaToForbiddenValue() throws Exception {
//        Database database = new MSSQLDatabase();
//        Database dbSpy = PowerMockito.spy(database);
//        when(dbSpy, method(MSSQLDatabase.class, "getConnectionSchemaName", null)).withNoArguments().thenReturn
//            ("myschema");
//        assertNull(dbSpy.getDefaultSchemaName());
//
//        dbSpy.setDefaultSchemaName("some_other_schema");
//    }

    @Test
    public void testEscapeDataTypeName() {
        Database database = getDatabase();
        assertEquals("MySchema.MyUDT", database.escapeDataTypeName("MySchema.MyUDT"));
        assertEquals("[MySchema€].[MyUDT€]", database.escapeDataTypeName("MySchema€.MyUDT€"));
        assertEquals("MySchema.[MyUDT]", database.escapeDataTypeName("MySchema.[MyUDT]"));
        assertEquals("[MySchema].MyUDT", database.escapeDataTypeName("[MySchema].MyUDT"));
        assertEquals("[MySchema].[MyUDT]", database.escapeDataTypeName("[MySchema].[MyUDT]"));
        assertEquals("[custom.types].OrderCode", database.escapeDataTypeName("[custom.types].OrderCode"));
        assertEquals("[custom.types].[Order.Code]", database.escapeDataTypeName("[custom.types].[Order.Code]"));
        assertEquals("[custom]].types].[Order.Code]", database.escapeDataTypeName("[custom]].types].[Order.Code]"));
        assertEquals("[Order.Code]", database.escapeDataTypeName("[Order.Code]"));
        assertEquals("\"custom.types\".\"Order.Code\"", database.escapeDataTypeName("\"custom.types\".\"Order.Code\""));
        assertEquals("\"custom\"\".types\".OrderCode", database.escapeDataTypeName("\"custom\"\".types\".OrderCode"));
    }

    @Test
    public void testUnescapeDataTypeName() {
        Database database = getDatabase();
        assertEquals("MySchema.MyUDT", database.unescapeDataTypeName("MySchema.MyUDT"));
        assertEquals("MySchema.MyUDT", database.unescapeDataTypeName("MySchema.[MyUDT]"));
        assertEquals("MySchema.MyUDT", database.unescapeDataTypeName("[MySchema].MyUDT"));
        assertEquals("MySchema.MyUDT", database.unescapeDataTypeName("[MySchema].[MyUDT]"));
    }

    @Test
    public void testUnescapeDataTypeString() {
        Database database = getDatabase();
        assertEquals("int", database.unescapeDataTypeString("int"));
        assertEquals("int", database.unescapeDataTypeString("[int]"));
        assertEquals("decimal(19, 2)", database.unescapeDataTypeString("decimal(19, 2)"));
        assertEquals("decimal(19, 2)", database.unescapeDataTypeString("[decimal](19, 2)"));
    }

    @ParameterizedTest
    @MethodSource("systemObjectsProvider")
    void testIsSystemObject(DatabaseObject example, boolean expected) {
        assertEquals(expected, database.isSystemObject(example));
    }

    private static Stream<Arguments> systemObjectsProvider() {
        return Stream.of(
            Arguments.of(new Table("some_catalog_name", "dbo", "systranschemas"), true),
            Arguments.of(new View("some_catalog_name", "dbo", "systranschemas"), true),
            Arguments.of(new Table("some_catalog_name", "dbo", "user_table"), false)
        );
    }

    @Override
    protected List<SqlVisitor> getExpectedSqlVisitors(Database database) {
        if (database instanceof MSSQLDatabase) {
            return MSSQLDatabase.addSqlVisitors(super.getExpectedSqlVisitors(database));
        }
        return super.getExpectedSqlVisitors(database);
    }

    @Test
    public void testEscapeTablespaceName_withoutSpaces() throws DatabaseException {
        // Given: A tablespace name without spaces
        try (Database database = new MSSQLDatabase()) {
            String tablespaceName = "MyTablespace";

            // When: Escaping the tablespace name
            String result = database.escapeTablespaceName(tablespaceName);

            // Then: The tablespace name should be properly escaped without additional quotes
            assertEquals("MyTablespace", result);
        } catch (final DatabaseException e) {
            throw e;
        }
    }

    @Test
    public void testEscapeTablespaceName_withSpaces() throws DatabaseException {
        // Given: A tablespace name with spaces
        try (Database database = new MSSQLDatabase()) {
            String tablespaceName = "My Tablespace";

            // When: Escaping the tablespace name
            String result = database.escapeTablespaceName(tablespaceName);

            // Then: The tablespace name should be bracket-escaped (spaces require brackets)
            assertEquals("[My Tablespace]", result);
        } catch (final DatabaseException e) {
            throw e;
        }
    }

    @Test
    public void testEscapeTablespaceName_null() throws DatabaseException {
        // Given: A null tablespace name
        try (Database database = new MSSQLDatabase()) {
            String tablespaceName = null;

            // When: Escaping the tablespace name
            String result = database.escapeTablespaceName(tablespaceName);

            // Then: The result should be null
            assertNull(result);
        } catch (final DatabaseException e) {
            throw e;
        }
    }

    @Test
    public void testEscapeTablespaceName_withParenthesis() throws DatabaseException {
        // Given: A tablespace name with parenthesis
        try (Database database = new MSSQLDatabase()) {
            String tablespaceName = "Tablespace(1)";

            // When: Escaping the tablespace name
            String result = database.escapeTablespaceName(tablespaceName);

            // Then: The tablespace name should not be escaped (treated as function)
            assertEquals("Tablespace(1)", result);
        } catch (final DatabaseException e) {
            throw e;
        }
    }

    @Test
    public void testEscapeTablespaceName_withSpecialCharacters() throws DatabaseException {
        // Given: A tablespace name with special characters
        try (Database database = new MSSQLDatabase()) {
            String tablespaceName = "My€Tablespace";

            // When: Escaping the tablespace name
            String result = database.escapeTablespaceName(tablespaceName);

            // Then: The tablespace name should be bracket-escaped
            assertEquals("[My€Tablespace]", result);
        } catch (final DatabaseException e) {
            throw e;
        }
    }

    @Test
    public void testEscapeTablespaceName_withSpacesAndSpecialCharacters() throws DatabaseException {
        // Given: A tablespace name with both spaces and special characters
        try (Database database = new MSSQLDatabase()) {
            String tablespaceName = "My €Tablespace";

            // When: Escaping the tablespace name
            String result = database.escapeTablespaceName(tablespaceName);

            // Then: The tablespace name should be bracket-escaped
            assertEquals("[My €Tablespace]", result);
        } catch (final DatabaseException e) {
            throw e;
        }
    }

    @ParameterizedTest
    @MethodSource("alreadyQuotedTablespaceNames")
    public void testEscapeTablespaceName_alreadyQuotedIsLeftUntouched(String tablespaceName) throws DatabaseException {
        // changelogs written for versions before 5.0.2 spell the filegroup as [PRIMARY]
        try (Database database = new MSSQLDatabase()) {
            assertEquals(tablespaceName, database.escapeTablespaceName(tablespaceName));
        }
    }

    private static Stream<String> alreadyQuotedTablespaceNames() {
        return Stream.of("[PRIMARY]", "[My Tablespace]", "\"PRIMARY\"", "\"My Tablespace\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"[Archive", "Archive]", "\"Archive", "Archive\"", "[", "\""})
    public void testEscapeTablespaceName_unterminatedQuoteIsStillEscaped(String name) throws DatabaseException {
        try (Database database = new MSSQLDatabase()) {
            String escaped = database.escapeTablespaceName(name);
            assertTrue(escaped.startsWith("[") && escaped.endsWith("]"),
                    "expected a bracket-quoted identifier but was: " + escaped);
        }
    }

    @Test
    public void testEscapeTablespaceName_reservedWordIsQuoted() throws DatabaseException {
        try (Database database = new MSSQLDatabase()) {
            assertEquals("[PRIMARY]", database.escapeTablespaceName("PRIMARY"));
        }
    }
}
