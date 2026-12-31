package liquibase.sqlgenerator.core

import liquibase.Scope
import liquibase.change.core.AddNotNullConstraintChange
import liquibase.change.core.DropNotNullConstraintChange
import liquibase.database.Database
import liquibase.database.DatabaseConnection
import liquibase.database.OfflineConnection
import liquibase.database.core.InformixDatabase
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.MariaDBDatabase
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.exception.DatabaseException
import liquibase.exception.UnexpectedLiquibaseException
import liquibase.executor.Executor
import liquibase.executor.ExecutorService
import liquibase.snapshot.SnapshotGeneratorFactory
import liquibase.statement.core.SetNullableStatement
import liquibase.statement.core.RawParameterizedSqlStatement
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Table
import org.mockito.ArgumentCaptor
import spock.lang.Specification

import static org.mockito.ArgumentMatchers.any
import static org.mockito.ArgumentMatchers.eq
import static org.mockito.Mockito.mock
import static org.mockito.Mockito.mockStatic
import static org.mockito.Mockito.verify
import static org.mockito.Mockito.verifyNoInteractions
import static org.mockito.Mockito.when

class SetNullableGeneratorTypeInferenceTest extends Specification {

    def generator = new SetNullableGenerator()

    def "infer the current type for #database.shortName with nullable=#nullable"() {
        given:
        database.connection = new OfflineConnection("offline:${database.shortName}", null)
        def statement = new SetNullableStatement("catalog_name", "schema_name", "my_table", "no_of_bugs", null, nullable)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(new Column("no_of_bugs").setType(new DataType("BIGINT")))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        expect:
        !generator.validate(statement, database, null).hasErrors()
        generator.generateSql(statement, database, null)[0].toSql() == prefix + suffix
        statement.columnDataType == null

        and: "the lookup includes catalog, schema, table and column"
        def column = capturedColumn(factory, database)
        column.name == "no_of_bugs"
        column.relation.name == "my_table"
        column.relation.schema.name == "schema_name"
        column.relation.schema.catalog.name == "catalog_name"

        cleanup:
        staticFactory?.close()

        where:
        database               | nullable | prefix                                                                 | suffix
        new MSSQLDatabase()    | false    | "ALTER TABLE catalog_name.schema_name.my_table ALTER COLUMN no_of_bugs " | "BIGINT NOT NULL"
        new MSSQLDatabase()    | true     | "ALTER TABLE catalog_name.schema_name.my_table ALTER COLUMN no_of_bugs " | "BIGINT NULL"
        new MySQLDatabase()    | false    | "ALTER TABLE catalog_name.my_table MODIFY no_of_bugs "                   | "BIGINT NOT NULL"
        new MySQLDatabase()    | true     | "ALTER TABLE catalog_name.my_table MODIFY no_of_bugs "                   | "BIGINT NULL"
        new MariaDBDatabase()  | false    | "ALTER TABLE catalog_name.my_table MODIFY no_of_bugs "                   | "BIGINT NOT NULL"
        new MariaDBDatabase()  | true     | "ALTER TABLE catalog_name.my_table MODIFY no_of_bugs "                   | "BIGINT NULL"
        new InformixDatabase() | false    | "ALTER TABLE catalog_name:schema_name.my_table MODIFY (no_of_bugs "      | "BIGINT NOT NULL)"
        new InformixDatabase() | true     | "ALTER TABLE catalog_name:schema_name.my_table MODIFY (no_of_bugs "      | "BIGINT)"
    }

    def "retain type parameters for #type on #database.shortName"() {
        given:
        database.connection = new OfflineConnection("offline:${database.shortName}", null)
        def statement = new SetNullableStatement(null, null, "my_table", "my_column", null, false)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(new Column("my_column").setType(type))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        expect:
        generator.generateSql(statement, database, null)[0].toSql().contains("my_column ${expected} NOT NULL")

        cleanup:
        staticFactory?.close()

        where:
        database              | type                                                                       | expected
        new MSSQLDatabase()   | new DataType("nvarchar").tap { columnSize = 120 }                            | "nvarchar(120)"
        new MSSQLDatabase()   | new DataType("decimal").tap { columnSize = 19; decimalDigits = 4 }            | "decimal(19, 4)"
        new MySQLDatabase()   | new DataType("varchar").tap { columnSize = 120 }                             | "VARCHAR(120)"
        new MariaDBDatabase() | new DataType("decimal").tap { columnSize = 19; decimalDigits = 4 }            | "DECIMAL(19, 4)"
        new MySQLDatabase()   | new DataType("int unsigned")                                                | "INT UNSIGNED"
        new MSSQLDatabase()   | new DataType("ntext")                                                       | "ntext"
        new MSSQLDatabase()   | new DataType("ntext").tap { columnSize = 1073741823 }                       | "ntext"
        new MSSQLDatabase()   | new DataType("text")                                                        | "text"
        new MSSQLDatabase()   | new DataType("image")                                                       | "image"
        new MSSQLDatabase()   | new DataType("nvarchar").tap { columnSize = 1073741823 }                    | "nvarchar(MAX)"
        new MSSQLDatabase()   | new DataType("varchar").tap { columnSize = 2147483647 }                     | "varchar(MAX)"
        new MSSQLDatabase()   | new DataType("varbinary").tap { columnSize = 2147483647 }                   | "varbinary(MAX)"
        new MSSQLDatabase()   | new DataType("bigint").tap { columnSize = 19; decimalDigits = 0 }           | "bigint"
        new MSSQLDatabase()   | new DataType("decimal").tap { columnSize = 19; decimalDigits = 0 }          | "decimal(19, 0)"
        new InformixDatabase() | new DataType("INT8")                                                      | "INT8"
        new MySQLDatabase()   | new DataType("DATE").tap { columnSize = 10 }                                | "DATE"
        new MariaDBDatabase() | new DataType("date").tap { columnSize = 10 }                                | "DATE"
        new MySQLDatabase()   | new DataType("varchar").tap { columnSize = 120; decimalDigits = 0 }          | "VARCHAR(120)"
        new MariaDBDatabase() | new DataType("varchar").tap { columnSize = 120; decimalDigits = 0 }          | "VARCHAR(120)"
        new MySQLDatabase()   | new DataType("decimal").tap { columnSize = 19; decimalDigits = 4 }           | "DECIMAL(19, 4)"
        new MySQLDatabase()   | new DataType("text").tap { columnSize = 65535 }                              | "TEXT"
        new MySQLDatabase()   | new DataType("blob").tap { columnSize = 65535 }                              | "BLOB"
        new MariaDBDatabase() | new DataType("text").tap { columnSize = 65535 }                              | "TEXT"
        new MySQLDatabase()   | new DataType("datetime").tap { columnSize = 6 }                              | "DATETIME(6)"
        new MySQLDatabase()   | new DataType("decimal").tap { columnSize = 19; decimalDigits = 0 }           | "DECIMAL(19, 0)"
    }

    def "Informix #typeName renders native parameter rules for nullable=#nullable"() {
        given:
        def database = new InformixDatabase()
        database.connection = new OfflineConnection("offline:informix", null)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column("my_column").setType(new DataType(typeName).tap {
                    columnSize = typeName.equalsIgnoreCase("date") ? 10 : 19
                    decimalDigits = typeName.equalsIgnoreCase("date") ? null : 4
                }))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        expect:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "my_column", null, nullable),
                database, null)[0].toSql() == "ALTER TABLE my_table MODIFY (my_column ${expected}" +
                (nullable ? ")" : " NOT NULL)")

        cleanup:
        staticFactory?.close()

        where:
        [typeName, expected, nullable] << [false, true].collectMany { nullable ->
            ["SMALLINT", "INT", "INTEGER", "INT8", "BIGINT", "DATE"].collectMany { name ->
                [[name, name, nullable], [name.toLowerCase(), name, nullable]]
            } + ["DECIMAL", "NUMERIC", "MONEY"].collect { name -> [name, "${name}(19, 4)", nullable] } +
                    ["DATETIME YEAR TO FRACTION(3)", "datetime year to fraction(6)",
                     "DATETIME YEAR TO SECOND", "INTERVAL DAY(3) TO SECOND",
                     "INTERVAL HOUR TO MINUTE", "VARCHAR(120)", "DECIMAL(12, 3)"].collect { name ->
                        [name, name, nullable]
                    }
        }
    }

    def "SQL Server #typeName size #size renders #expected for nullable=#nullable"() {
        given:
        def database = new MSSQLDatabase()
        database.connection = Mock(DatabaseConnection)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column("my_column").setType(new DataType(typeName).tap { columnSize = size }))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        expect:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "my_column", null, nullable),
                database, null)[0].toSql() == "ALTER TABLE my_table ALTER COLUMN my_column ${typeName}(${expected})" +
                (nullable ? " NULL" : " NOT NULL")

        cleanup:
        staticFactory?.close()

        where:
        [typeName, size, expected, nullable] << ["nvarchar", "varchar", "varbinary"].collectMany { name ->
            [false, true].collectMany { nullable ->
                [[name, -1, "MAX", nullable], [name, 120, "120", nullable],
                 [name, name == "nvarchar" ? 4000 : 8000, name == "nvarchar" ? "4000" : "8000", nullable],
                 [name, Integer.MAX_VALUE, "MAX", nullable]]
            }
        }
    }

    def "inferred SQL Server alias #alias keeps its own schema for nullable=#nullable"() {
        given:
        def database = new MSSQLDatabase()
        database.connection = Mock(DatabaseConnection)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column(Table, null, "sales", "orders", "code").setType(
                        new DataType(alias).tap { columnSize = 40; decimalDigits = 0 }))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        expect:
        generator.generateSql(new SetNullableStatement(null, "sales", "orders", "code", null, nullable),
                database, null)[0].toSql() == "ALTER TABLE sales.orders ALTER COLUMN code ${alias}" +
                (nullable ? " NULL" : " NOT NULL")

        cleanup:
        staticFactory?.close()

        where:
        [alias, nullable] << [["types.OrderCode", "[custom types].[Order Code]",
                "[custom.types].OrderCode", "types.[Order.Code]", "[custom.types].[Order.Code]",
                "[custom]].types].[Order.Code]", "[types].[Order(Code)]",
                "[custom(types)].[OrderCode]", "[custom(types)].[Order(Code)]",
                "[custom]](types)].[Order]](Code)]"], [false, true]].combinations()
    }

    def "inferred SQL Server XML preserves #nativeType for nullable=#nullable"() {
        given:
        def database = new MSSQLDatabase() {
            @Override
            String getDefaultSchemaName() { "dbo" }
        }
        database.connection = Mock(DatabaseConnection) {
            getCatalog() >> "default_catalog"
        }
        def executor = Mock(Executor)
        def executors = Scope.currentScope.getSingleton(ExecutorService)
        executors.setExecutor("jdbc", database, executor)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column("payload").setType(new DataType("xml")))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        when:
        def sql = generator.generateSql(new SetNullableStatement(catalog, schema, "orders", "payload", null, nullable),
                database, null)[0].toSql()

        then:
        1 * executor.queryForObject({ RawParameterizedSqlStatement query ->
            query.parameters == [schema ?: "dbo", "orders", "payload"] &&
                    query.sql.contains("[${catalog ?: 'default_catalog'}].sys.columns") &&
                    query.sql.contains("xml_collection_id") && query.sql.contains("is_xml_document") &&
                    query.sql.contains("QUOTENAME")
        }, String) >> nativeType
        sql.endsWith("ALTER COLUMN payload ${nativeType}" + (nullable ? " NULL" : " NOT NULL"))

        cleanup:
        staticFactory?.close()
        executors.clearExecutor("jdbc", database)

        where:
        [nativeType, nullable, catalog, schema] << [["xml", "xml(DOCUMENT [types].[PayloadSchema])",
                "xml(CONTENT [custom]](types)].[Payload.Schema])"], [false, true],
                [null, "archive"], [null, "sales"]].combinations()
    }

    def "SQL Server XML inference fails safely when metadata is unavailable"() {
        given:
        def database = new MSSQLDatabase() {
            @Override
            String getDefaultSchemaName() { "dbo" }
        }
        database.connection = offline ? new OfflineConnection("offline:mssql", null) : Mock(DatabaseConnection)
        database.defaultCatalogName = "catalog"
        def executor = Mock(Executor)
        def executors = Scope.currentScope.getSingleton(ExecutorService)
        executors.setExecutor("jdbc", database, executor)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column("payload").setType(new DataType("xml")))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        when:
        generator.generateSql(new SetNullableStatement(null, null, "orders", "payload", null, nullable), database, null)

        then:
        (offline ? 0 : 1) * executor.queryForObject(_, String) >> {
            if (result instanceof Exception) {
                throw result
            }
            result
        }
        def e = thrown(UnexpectedLiquibaseException)
        e.message.contains("Specify columnDataType explicitly")

        cleanup:
        staticFactory?.close()
        executors.clearExecutor("jdbc", database)

        where:
        [offline, result, nullable] << [[false, true], [null, " ", new DatabaseException("metadata denied")],
                [false, true]].combinations()
    }

    def "explicit SQL Server typed XML does not require metadata"() {
        expect:
        generator.generateSql(new SetNullableStatement(null, null, "orders", "payload", type, nullable),
                new MSSQLDatabase(), null)[0].toSql().endsWith("payload ${type}" + (nullable ? " NULL" : " NOT NULL"))

        where:
        [type, nullable] << [["xml(DOCUMENT [dbo].[PayloadSchema])", "xml(CONTENT [dbo].[PayloadSchema])"],
                [false, true]].combinations()
    }

    def "explicit SQL Server ntext retains legacy conversion"() {
        expect:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "my_column", "ntext", false),
                new MSSQLDatabase(), null)[0].toSql() == "ALTER TABLE my_table ALTER COLUMN my_column nvarchar (max) NOT NULL"
    }

    def "explicit types preserve existing behavior without reading metadata on #database.shortName"() {
        given:
        def factory = mock(SnapshotGeneratorFactory)
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)
        def statement = new SetNullableStatement(null, null, "my_table", "no_of_bugs", "SMALLINT", false)

        expect:
        generator.generateSql(statement, database, null)[0].toSql().toUpperCase().contains("SMALLINT NOT NULL")
        verifyNoInteractions(factory)

        cleanup:
        staticFactory?.close()

        where:
        database << [new MSSQLDatabase(), new MySQLDatabase(), new MariaDBDatabase(), new InformixDatabase()]
    }

    def "preserve native enum and set members on #database.shortName: #definition"() {
        given:
        database.connection = Mock(DatabaseConnection)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column("my_column").setType(new DataType(definition)))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        expect:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "my_column", null, false),
                database, null)[0].toSql() == "ALTER TABLE my_table MODIFY my_column ${definition} NOT NULL"

        cleanup:
        staticFactory?.close()

        where:
        [database, definition] << [[new MySQLDatabase(), new MariaDBDatabase()],
                ["ENUM('a)b','x')", "ENUM('a','x')", "SET('a)b','x')", "SET('a','x')",
                 "enum('a(b','x')", "set('a,b','x')", "ENUM('a''b)c','x')",
                 "ENUM('set(','reset(','enum(')", "SET('set(','reset(','enum(')"]].combinations()
    }

    def "reject inferred #definition without members on #database.shortName for nullable=#nullable"() {
        given:
        database.connection = Mock(DatabaseConnection)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column("my_column").setType(new DataType(definition)))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        when:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "my_column", null, nullable),
                database, null)

        then:
        def e = thrown(UnexpectedLiquibaseException)
        e.message.contains("my_table.my_column")
        e.message.contains("Specify columnDataType explicitly")

        cleanup:
        staticFactory?.close()

        where:
        [database, definition, nullable] << [[new MySQLDatabase(), new MariaDBDatabase()],
                ["ENUM", "SET", " enum ", " set "], [false, true]].combinations()
    }

    def "preserve physical #database.shortName type #nativeType despite JDBC reporting #snapshotType"() {
        given:
        database.connection = Mock(DatabaseConnection)
        database.defaultCatalogName = "default_catalog"
        def executor = Mock(Executor)
        def executors = Scope.currentScope.getSingleton(ExecutorService)
        executors.setExecutor("jdbc", database, executor)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column("my_column").setType(new DataType(snapshotType).tap { columnSize = size }))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        when:
        def sql = generator.generateSql(new SetNullableStatement(catalog, null, "my_table", "my_column", null, nullable),
                database, null)[0].toSql()

        then:
        1 * executor.queryForObject({ RawParameterizedSqlStatement query ->
            query.sql.contains("SELECT COLUMN_TYPE FROM INFORMATION_SCHEMA.COLUMNS") &&
                    query.parameters == [catalog ?: "default_catalog", "my_table", "my_column"]
        }, String) >> nativeType
        sql.endsWith("my_column ${nativeType}" + (nullable ? " NULL" : " NOT NULL"))

        cleanup:
        staticFactory?.close()
        executors.clearExecutor("jdbc", database)

        where:
        database              | snapshotType | size | nativeType   | catalog          | nullable
        new MySQLDatabase()   | "BIT"        | 1    | "bit(1)"     | "named_catalog"  | false
        new MySQLDatabase()   | "BIT"        | 1    | "tinyint(1)" | "named_catalog"  | false
        new MySQLDatabase()   | "TINYINT"    | 1    | "tinyint(1)" | null             | true
        new MySQLDatabase()   | "BIT"        | 8    | "bit(8)"     | null             | true
        new MySQLDatabase()   | "BIT"        | 1    | "bit(1)"     | null             | true
        new MySQLDatabase()   | "BIT"        | 1    | "tinyint(1)" | null             | true
        new MySQLDatabase()   | "TINYINT"    | 1    | "tinyint(1) unsigned" | null     | false
        new MariaDBDatabase() | "BIT"        | null | "bit(8)"     | "named_catalog"  | false
        new MariaDBDatabase() | "BIT"        | null | "bit(8)"     | null             | true
        new MariaDBDatabase() | "BIT"        | null | "bit(1)"     | null             | false
        new MariaDBDatabase() | "BIT"        | null | "bit(64)"    | null             | true
        new MySQLDatabase()   | "TIME"       | 10   | "time(0)"    | null             | false
        new MySQLDatabase()   | "TIME"       | 10   | "time(0)"    | null             | true
        new MySQLDatabase()   | "TIME"       | 17   | "time(6)"    | null             | false
        new MySQLDatabase()   | "TIME"       | 17   | "time(6)"    | null             | true
        new MariaDBDatabase() | "TIME"       | 10   | "time(0)"    | null             | false
        new MariaDBDatabase() | "TIME"       | 10   | "time(0)"    | null             | true
        new MariaDBDatabase() | "TIME"       | 17   | "time(6)"    | null             | false
        new MariaDBDatabase() | "TIME"       | 17   | "time(6)"    | null             | true
    }

    def "preserve #database.shortName spatial subtype #nativeType for nullable=#nullable"() {
        given:
        database.connection = Mock(DatabaseConnection)
        database.defaultCatalogName = "default_catalog"
        def executor = Mock(Executor)
        def executors = Scope.currentScope.getSingleton(ExecutorService)
        executors.setExecutor("jdbc", database, executor)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column("shape").setType(new DataType(snapshotType)))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        when:
        def sql = generator.generateSql(new SetNullableStatement(null, "archive", "places", "shape", null, nullable),
                database, null)[0].toSql()

        then:
        1 * executor.queryForObject({ RawParameterizedSqlStatement query ->
            query.sql.contains("SELECT COLUMN_TYPE FROM INFORMATION_SCHEMA.COLUMNS") &&
                    query.parameters == ["archive", "places", "shape"]
        }, String) >> nativeType
        sql == "ALTER TABLE archive.places MODIFY shape ${nativeType}" + (nullable ? " NULL" : " NOT NULL")

        cleanup:
        staticFactory?.close()
        executors.clearExecutor("jdbc", database)

        where:
        [database, snapshotType, nativeType, nullable] << [new MySQLDatabase(), new MariaDBDatabase()].collectMany { db ->
            ["geometry", "point", "linestring", "polygon", "multipoint", "multilinestring", "multipolygon",
             "geometrycollection"].collectMany { nativeType ->
                [false, true].collectMany { nullable ->
                    [[db, "GEOMETRY", nativeType, nullable], [db, nativeType.toUpperCase(), nativeType, nullable]]
                }
            }
        }
    }

    def "MySQL native type lookup targets #expectedCatalog with catalog=#catalog and schema=#schema"() {
        given:
        def database = new MySQLDatabase()
        database.connection = Mock(DatabaseConnection)
        database.defaultCatalogName = "default_catalog"
        def executor = Mock(Executor)
        def executors = Scope.currentScope.getSingleton(ExecutorService)
        executors.setExecutor("jdbc", database, executor)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column("my_column").setType(new DataType(snapshotType).tap { columnSize = 1 }))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        when:
        def sql = generator.generateSql(new SetNullableStatement(catalog, schema, "my_table", "my_column", null, nullable),
                database, null)[0].toSql()

        then:
        1 * executor.queryForObject({ RawParameterizedSqlStatement query ->
            query.parameters == [expectedCatalog, "my_table", "my_column"]
        }, String) >> nativeType
        sql == "ALTER TABLE ${expectedTable} MODIFY my_column ${nativeType}" + (nullable ? " NULL" : " NOT NULL")

        cleanup:
        staticFactory?.close()
        executors.clearExecutor("jdbc", database)

        where:
        catalog         | schema    | expectedCatalog | expectedTable          | snapshotType | nativeType   | nullable
        null            | "archive" | "archive"       | "archive.my_table"     | "BIT"        | "bit(1)"     | false
        null            | "archive" | "archive"       | "archive.my_table"     | "TINYINT"    | "tinyint(1)" | true
        "named_catalog" | "archive" | "named_catalog" | "named_catalog.my_table" | "BIT"      | "bit(1)"     | true
        "named_catalog" | "archive" | "named_catalog" | "named_catalog.my_table" | "TINYINT"  | "tinyint(1)" | false
        null            | null      | "default_catalog" | "default_catalog.my_table" | "BIT"  | "bit(1)"     | false
    }

    def "fail rather than guess when native #database.shortName type metadata is unavailable"() {
        given:
        database.connection = Mock(DatabaseConnection)
        database.defaultCatalogName = "my_catalog"
        def executor = Mock(Executor)
        executor.queryForObject(_, String) >> { result }
        def executors = Scope.currentScope.getSingleton(ExecutorService)
        executors.setExecutor("jdbc", database, executor)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column("my_column").setType(new DataType(snapshotType).tap { columnSize = 1 }))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        when:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "my_column", null, false), database, null)

        then:
        def e = thrown(UnexpectedLiquibaseException)
        e.message.contains("Specify columnDataType explicitly")

        cleanup:
        staticFactory?.close()
        executors.clearExecutor("jdbc", database)

        where:
        [database, result, snapshotType] << [[new MySQLDatabase(), new MariaDBDatabase()],
                [null, " "], ["BIT", "GEOMETRY", "TIME"]].combinations()
    }

    def "offline #database.shortName #snapshotType snapshots fail rather than change the physical type"() {
        given:
        database.connection = new OfflineConnection("offline:${database.shortName}", null)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column("my_column").setType(new DataType(snapshotType).tap { columnSize = 1 }))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        when:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "my_column", null, false), database, null)

        then:
        def e = thrown(UnexpectedLiquibaseException)
        e.message.contains("Specify columnDataType explicitly")

        cleanup:
        staticFactory?.close()

        where:
        [database, snapshotType] << [[new MySQLDatabase(), new MariaDBDatabase()], ["BIT", "GEOMETRY", "TIME"]].combinations()
    }

    def "explicit MySQL BIT retains legacy conversion"() {
        expect:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "my_column", "BIT(1)", false),
                new MySQLDatabase(), null)[0].toSql() == "ALTER TABLE my_table MODIFY my_column TINYINT(1) NOT NULL"
    }

    def "explicit MariaDB BIT retains its width without a metadata connection"() {
        expect:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "my_column", "BIT(8)", false),
                new MariaDBDatabase(), null)[0].toSql() == "ALTER TABLE my_table MODIFY my_column BIT(8) NOT NULL"
    }

    def "fail with actionable guidance if the column or type is missing"() {
        given:
        def database = new MSSQLDatabase()
        database.connection = Mock(DatabaseConnection)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(column)
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        when:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "no_of_bugs", null, false), database, null)

        then:
        def e = thrown(UnexpectedLiquibaseException)
        e.message.contains("my_table.no_of_bugs")
        e.message.contains("Specify columnDataType explicitly")

        cleanup:
        staticFactory?.close()

        where:
        column << [null, new Column("no_of_bugs"), new Column("no_of_bugs").setType(new DataType())]
    }

    def "report metadata errors without losing the cause"() {
        given:
        def database = new MSSQLDatabase()
        database.connection = Mock(DatabaseConnection)
        def cause = new DatabaseException("metadata access denied")
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenThrow(cause)
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        when:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "no_of_bugs", null, false), database, null)

        then:
        def e = thrown(UnexpectedLiquibaseException)
        e.message.contains("Specify columnDataType explicitly")
        e.cause.is(cause)

        cleanup:
        staticFactory?.close()
    }

    def "resolve blank types and refresh metadata on each generation"() {
        given:
        def database = new MSSQLDatabase()
        database.connection = Mock(DatabaseConnection)
        def statement = new SetNullableStatement(null, null, "my_table", "my_column", " ", false)
        def factory = mock(SnapshotGeneratorFactory)
        when(factory.createSnapshot(any(Column), eq(database))).thenReturn(
                new Column("my_column").setType(new DataType("BIGINT")),
                new Column("my_column").setType(new DataType("SMALLINT")))
        def staticFactory = mockStatic(SnapshotGeneratorFactory)
        staticFactory.when(SnapshotGeneratorFactory::getInstance).thenReturn(factory)

        expect:
        generator.generateSql(statement, database, null)[0].toSql().endsWith("BIGINT NOT NULL")
        generator.generateSql(statement, database, null)[0].toSql().endsWith("SMALLINT NOT NULL")
        statement.columnDataType == " "

        cleanup:
        staticFactory?.close()
    }

    def "no metadata is needed for validation, statement creation or rollback creation"() {
        given:
        def database = new MSSQLDatabase()
        def change = new AddNotNullConstraintChange(tableName: "my_table", columnName: "no_of_bugs")
        def drop = new DropNotNullConstraintChange(tableName: "my_table", columnName: "no_of_bugs")

        expect:
        !change.validate(database).hasErrors()
        !drop.validate(database).hasErrors()
        change.generateStatements(database)[0].columnDataType == null
        change.generateRollbackStatements(database)[0].columnDataType == null
        drop.generateStatements(database)[0].columnDataType == null
        drop.generateRollbackStatements(database)[0].columnDataType == null
    }

    def "databases with nullability-only syntax do not need metadata"() {
        expect:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "my_column", null, false),
                new PostgresDatabase(), null)[0].toSql() == "ALTER TABLE my_table ALTER COLUMN  my_column SET NOT NULL"
    }

    def "missing connection fails with explicit type guidance"() {
        when:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "my_column", null, false),
                new MSSQLDatabase(), null)

        then:
        def e = thrown(UnexpectedLiquibaseException)
        e.message.contains("Specify columnDataType explicitly")
    }

    def "offline SQL generation without a snapshot fails with explicit type guidance"() {
        given:
        def database = new MSSQLDatabase()
        database.connection = new OfflineConnection("offline:mssql", null)

        when:
        generator.generateSql(new SetNullableStatement(null, null, "my_table", "my_column", null, false), database, null)

        then:
        def e = thrown(UnexpectedLiquibaseException)
        e.message.contains("Specify columnDataType explicitly")
    }

    private Column capturedColumn(SnapshotGeneratorFactory factory, Database database) {
        def column = ArgumentCaptor.forClass(Column)
        verify(factory).createSnapshot(column.capture(), eq(database))
        return column.value
    }
}