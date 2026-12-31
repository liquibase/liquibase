package liquibase.snapshot.jvm

import liquibase.Scope
import liquibase.database.OfflineConnection
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.MariaDBDatabase
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.executor.Executor
import liquibase.executor.ExecutorService
import liquibase.snapshot.CachedRow
import liquibase.snapshot.SnapshotGeneratorFactory
import liquibase.sqlgenerator.core.SetNullableGenerator
import liquibase.statement.DatabaseFunction
import liquibase.statement.core.RawParameterizedSqlStatement
import liquibase.statement.core.SetNullableStatement
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Table
import spock.lang.Specification
import spock.lang.Unroll

import java.sql.Types

import static org.mockito.ArgumentMatchers.any
import static org.mockito.ArgumentMatchers.eq
import static org.mockito.Mockito.mock
import static org.mockito.Mockito.mockStatic
import static org.mockito.Mockito.when

class ColumnSnapshotGeneratorTest extends Specification {
    private ColumnSnapshotGenerator columnSnapshotGenerator

    void setup() {
        columnSnapshotGenerator = new ColumnSnapshotGenerator()
    }

    // Regression test for LB-2110
    def "ReadDataType does not specify COLUMN_SIZE for postgres Arrays"() {
        given:
        def columnMetadata = new HashMap<String, Object>()
        columnMetadata.put("TYPE_NAME", "_numeric")
        columnMetadata.put("DATA_TYPE", 2003)
        columnMetadata.put("COLUMN_SIZE", 131089)

        when:
        def dataType = columnSnapshotGenerator
                .readDataType(new CachedRow(columnMetadata), new Column(), new PostgresDatabase())

        then:
        dataType.getColumnSize() == null
        dataType.getTypeName() == "numeric[]"
    }

    def "SQL Server snapshots qualify alias types with their own schema"() {
        given:
        def database = new MSSQLDatabase()
        def column = new Column(Table, "catalog", "sales", "orders", "code")
        def metadata = new CachedRow([TYPE_NAME: typeName, TYPE_SCHEMA: typeSchema,
                IS_USER_DEFINED: true, DATA_TYPE: Types.OTHER, COLUMN_SIZE: 40, DECIMAL_DIGITS: 0])

        when:
        def type = columnSnapshotGenerator.readDataType(metadata, column, database)

        then:
        type.typeName == expected
        type.columnSize == null
        type.decimalDigits == null
        type.toString() == expected

        where:
        typeSchema       | typeName      | expected
        "types"          | "OrderCode"   | "[types].[OrderCode]"
        "custom types"   | "OrderCode"   | "[custom types].[OrderCode]"
        "types"          | "Order Code"  | "[types].[Order Code]"
        "custom.types"   | "OrderCode"   | "[custom.types].[OrderCode]"
        "types"          | "Order.Code"  | "[types].[Order.Code]"
        "custom.types"   | "Order.Code"  | "[custom.types].[Order.Code]"
        "custom].types"  | "Order.Code"  | "[custom]].types].[Order.Code]"
        "types"          | "Order(Code)" | "[types].[Order(Code)]"
        "custom(types)"  | "OrderCode"   | "[custom(types)].[OrderCode]"
        "custom(types)"  | "Order(Code)" | "[custom(types)].[Order(Code)]"
        "custom](types)" | "Order](Code)" | "[custom]](types)].[Order]](Code)]"
    }

    def "SQL Server datetime2 precision #precision survives snapshot and nullability inference for nullable=#nullable"() {
        given:
        def database = new MSSQLDatabase()
        database.connection = new OfflineConnection("offline:mssql", null)
        def column = new Column(Table, null, "sales", "orders", "created_at")
        def metadata = new CachedRow([TYPE_NAME: "datetime2", DATA_TYPE: Types.TIMESTAMP,
                COLUMN_SIZE: 27, DECIMAL_DIGITS: precision])

        when:
        def type = columnSnapshotGenerator.readDataType(metadata, column, database)
        column.type = type
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(column)
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)
        def sql = new SetNullableGenerator().generateSql(
                new SetNullableStatement(null, "sales", "orders", "created_at", null, nullable), database, null)[0].toSql()

        then:
        type.columnSize == expectedSize
        type.decimalDigits == null
        sql == "ALTER TABLE sales.orders ALTER COLUMN created_at ${expectedType}" + (nullable ? " NULL" : " NOT NULL")

        cleanup:
        staticFactory?.close()

        where:
        [precision, expectedSize, expectedType, nullable] << [false, true].collectMany { nullable ->
            [[0, 0, "datetime2(0)", nullable], [3, 3, "datetime2(3)", nullable],
             [7, null, "datetime2", nullable]]
        }
    }

    def "ReadDataType specifies column size for modifiable data types"() {
        given:
        def columnMetadata = new HashMap<String, Object>()
        columnMetadata.put("TYPE_NAME", "varchar")
        columnMetadata.put("DATA_TYPE", 12)
        columnMetadata.put("COLUMN_SIZE", 100)

        when:
        def dataType = columnSnapshotGenerator
                .readDataType(new CachedRow(columnMetadata), new Column(), new PostgresDatabase())

        then:
        dataType.getColumnSize() == 100
        dataType.getTypeName() == "varchar"
    }

    def "ReadDataType specifies column size for mysql datetime data fsp"() {
        given:
        def columnMetadata = new HashMap<String, Object>()
        columnMetadata.put("TYPE_NAME", "datetime")
        columnMetadata.put("DATA_TYPE", 93)
        columnMetadata.put("COLUMN_SIZE", 25)

        when:
        def dataType = columnSnapshotGenerator
                .readDataType(new CachedRow(columnMetadata), new Column(), new MySQLDatabase())

        then:
        dataType.getColumnSize() == 5
        dataType.getTypeName() == "datetime"
    }

    /**
     * MySQL Connector/J with tinyInt1isBit=true (the driver default) reports TINYINT(1)
     * columns as TYPE_NAME="BIT", DATA_TYPE=Types.BIT (-7), COLUMN_SIZE=1.
     * readDataType must preserve the type name as reported by JDBC ("BIT") so that the
     * upstream BooleanType.toDatabaseDataType fix can normalise it to TINYINT(1).
     * This test verifies that readDataType correctly passes through the "BIT" type name
     * and column size of 1 for MySQL without altering them at the snapshot level.
     */
    def "ReadDataType preserves BIT type name for MySQL TINYINT(1) JDBC artifact"() {
        given:
        def columnMetadata = new HashMap<String, Object>()
        columnMetadata.put("TYPE_NAME", "BIT")
        columnMetadata.put("DATA_TYPE", -7)   // java.sql.Types.BIT
        columnMetadata.put("COLUMN_SIZE", 1)

        when:
        def dataType = columnSnapshotGenerator
                .readDataType(new CachedRow(columnMetadata), new Column(), new MySQLDatabase())

        then:
        dataType.getTypeName() == "BIT"
        dataType.getColumnSize() == 1
    }

    def "normalize only the leading ENUM or SET keyword on #database.shortName: #definition"() {
        given:
        def executor = Mock(Executor)
        def executors = Scope.currentScope.getSingleton(ExecutorService)
        executors.setExecutor("jdbc", database, executor)
        def column = new Column(Table, "catalog", "schema", "table", "col")

        when:
        def type = columnSnapshotGenerator.readDataType(new CachedRow([TYPE_NAME: typeName]), column, database)

        then:
        1 * executor.queryForObject({ RawParameterizedSqlStatement query ->
            query.parameters == ["catalog", "table", "col"]
        }, String) >> definition
        type.typeName == expected
        type.toString() == expected

        cleanup:
        executors.clearExecutor("jdbc", database)

        where:
        [database, typeName, definition, expected] << [new MySQLDatabase(), new MariaDBDatabase()].collectMany { db ->
            [
                [db, "enum", "enum('set(','reset(','enum(','a)b')", "ENUM('set(','reset(','enum(','a)b')"],
                [db, "set", "set('set(','reset(','enum(','a)b')", "SET('set(','reset(','enum(','a)b')"],
                [db, "ENUM", "ENUM('enum(','set(')", "ENUM('enum(','set(')"],
                [db, "SET", "SET('enum(','set(')", "SET('enum(','set(')"],
                [db, "enum", "enum('a','x')", "ENUM('a','x')"],
                [db, "set", "set('a','x')", "SET('a','x')"]
            ]
        }
    }

    def "resolve #typeName lookup database on #database.shortName with catalog=#catalog and schema=#schema"() {
        given:
        database.defaultCatalogName = "default_catalog"
        def executor = Mock(Executor)
        def executors = Scope.currentScope.getSingleton(ExecutorService)
        executors.setExecutor("jdbc", database, executor)
        def column = new Column(Table, catalog, schema, "table", "col")

        when:
        def type = columnSnapshotGenerator.readDataType(new CachedRow([TYPE_NAME: typeName]), column, database)

        then:
        1 * executor.queryForObject({ RawParameterizedSqlStatement query ->
            query.parameters == [expectedCatalog, "table", "col"]
        }, String) >> "${typeName}('a)b','set(')".toString()
        type.typeName == "${typeName.toUpperCase()}('a)b','set(')"

        cleanup:
        executors.clearExecutor("jdbc", database)

        where:
        [database, typeName, catalog, schema, expectedCatalog] << [new MySQLDatabase(), new MariaDBDatabase()].collectMany { db ->
            ["enum", "set"].collectMany { name ->
                [[db, name, "archive", null, "archive"],
                 [db, name, null, "archive", "archive"],
                 [db, name, null, null, "default_catalog"],
                 [db, name, "archive", "other_database", "archive"]]
            }
        }
    }

    @Unroll
    def "readDefaultValue"() {
        given:
        if (db instanceof MySQLDatabase) {
            def executor = Mock(Executor)
            executor.queryForObject(_, _) >> null
            Scope.currentScope.getSingleton(ExecutorService).setExecutor("jdbc", db, executor)
        }

        expect:
        columnSnapshotGenerator.readDefaultValue(new CachedRow(["COLUMN_DEF": columnValue]), column(datatype), db) == expected

        where:
        columnValue          | datatype  | db                     | expected
        null                 | "varchar" | new MSSQLDatabase()    | null
        "(NULL)"             | "varchar" | new MSSQLDatabase()    | new DatabaseFunction("null")
        "3"                  | "int"     | new PostgresDatabase() | 3
        3                    | "int"     | new PostgresDatabase() | 3
        "(3)::real"          | "float"   | new PostgresDatabase() | 3
        "3::real"            | "float"   | new PostgresDatabase() | 3
        "'a value'::varchar" | "varchar" | new PostgresDatabase() | "a value"
        "NULL"               | "enum"    | new MySQLDatabase()    | null
        "NULL"               | "varchar" | new MySQLDatabase()    | "NULL"
        3                    | "enum"    | new MySQLDatabase()    | 3
    }

    private static Column column(String datatype) {
        new Column(Table, "catalog", "schema", "table", "col").setType(new DataType(datatype))
    }

    @Unroll
    def "read PostgreSQL real default #columnValue from JDBC metadata"() {
        given:
        def database = new PostgresDatabase()
        def column = new Column("col")
        def metadata = new CachedRow([
                "TYPE_NAME": "float4",
                "DATA_TYPE": Types.REAL,
                "COLUMN_SIZE": 8,
                "COLUMN_DEF": columnValue
        ])
        column.setType(columnSnapshotGenerator.readDataType(metadata, column, database))

        expect:
        columnSnapshotGenerator.readDefaultValue(metadata, column, database) == expected

        where:
        columnValue             | expected
        null                    | null
        "3"                     | new BigDecimal("3")
        "0.0"                   | new BigDecimal("0.0")
        "(3)::real"             | new BigDecimal("3")
        "'-1'::integer"         | new BigDecimal("-1")
        "(0.0)::real"           | new DatabaseFunction("(0.0)::real")
        "((1 + 2))::real"       | new DatabaseFunction("((1 + 2))::real")
        "('-1'::integer)::real" | new DatabaseFunction("('-1'::integer)::real")
        "random()"              | new DatabaseFunction("random()")
    }
}
