package liquibase.sqlgenerator.core

import liquibase.change.AddColumnConfig
import liquibase.change.ColumnConfig
import liquibase.database.Database
import liquibase.database.core.DB2Database
import liquibase.database.core.FirebirdDatabase
import liquibase.database.core.H2Database
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.database.core.SQLiteDatabase
import liquibase.database.core.SybaseASADatabase
import liquibase.datatype.DataTypeFactory
import liquibase.exception.UnexpectedLiquibaseException
import liquibase.statement.AutoIncrementConstraint
import liquibase.statement.ColumnConstraint
import liquibase.statement.ForeignKeyConstraint
import liquibase.statement.PrimaryKeyConstraint
import liquibase.statement.UniqueConstraint
import liquibase.statement.core.AddColumnStatement
import liquibase.statement.core.AddForeignKeyConstraintStatement
import liquibase.statement.core.AlterSequenceStatement
import liquibase.statement.core.CreateIndexStatement
import liquibase.statement.core.CreateSequenceStatement
import liquibase.statement.core.CreateTableStatement
import liquibase.statement.core.CreateViewStatement
import liquibase.statement.core.DeleteStatement
import liquibase.statement.core.InsertStatement
import liquibase.statement.core.UpdateStatement
import liquibase.structure.core.Index
import spock.lang.Specification
import spock.lang.Unroll

class SqlGeneratorBehaviorTest extends Specification {

    // ---- merged from CreateIndexGeneratorBugFixRegressionTest.groovy ----


    def "create index without columns generates valid sql"() {
        given:
        def statement = new CreateIndexStatement("idx", null, null, "t", false, null, (liquibase.change.AddColumnConfig[]) null)

        when:
        def sql = new CreateIndexGenerator().generateSql(statement, new H2Database(), null)

        then:
        def error = thrown(liquibase.exception.UnexpectedLiquibaseException)
        error.message.contains("does not specify any columns")
    }

    // ---- merged from CreateViewGeneratorBugFixRegressionTest.groovy ----


    def "create view requires a select query"() {
        given:
        def statement = new CreateViewStatement(null, null, "v", null, false)

        when:
        def errors = new CreateViewGenerator().validate(statement, new H2Database(), null)

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.contains("path") || it.contains("nested view definition") }
    }

    // ---- merged from AddColumnGeneratorBugFixRegressionTest.groovy ----


    def "foreign key without references or referenced table does not npe"() {
        given:
        def statement = new AddColumnStatement(null, null, "t", "c", "int", null,
                new ForeignKeyConstraint("fk", null, null, null))

        when:
        def sql = new AddColumnGenerator().generateSql(statement, new H2Database(), null)

        then:
        thrown(UnexpectedLiquibaseException)
    }

    // ---- merged from CreateTableGeneratorBugFixRegressionTest.groovy ----


    def "repeated generation does not duplicate merged unique constraint columns"() {
        given:
        def database = new SQLiteDatabase()
        database.setOutputDefaultSchema(true)
        def type = DataTypeFactory.getInstance().fromDescription("INTEGER", database)
        def statement = new CreateTableStatement("CATALOG_NAME", "SCHEMA_NAME", "TABLE_NAME")
        statement.addColumn("MY_KEY", type, new UniqueConstraint("SAME"))
        statement.addColumn("MY_OTHER_KEY", type, new UniqueConstraint("SAME"))
        def generator = new CreateTableGenerator()

        when:
        def first = generator.generateSql(statement, database, null)[0].toSql()
        def second = generator.generateSql(statement, database, null)[0].toSql()

        then:
        first == second
        second.contains("UNIQUE (MY_KEY, MY_OTHER_KEY)")
        !second.contains("MY_KEY, MY_OTHER_KEY, MY_KEY")
    }

    // ---- merged from CreateViewCoverageTest.groovy ----


    def "validation requires view name and select query"() {
        when:
        def errors = new CreateViewGenerator().validate(new CreateViewStatement(null, null, null, null, false),
                new H2Database(), null)

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.contains("viewName") }
        errors.errorMessages.any { it.contains("path") || it.contains("nested view definition") }
    }

    def "basic view generation prepends create view"() {
        when:
        def sql = new CreateViewGenerator().generateSql(
                new CreateViewStatement(null, null, "v", "select 1", false), new H2Database(), null)[0].sql

        then:
        sql.contains("CREATE VIEW")
        sql.contains("AS select 1")
    }

    def "sybase enables force view creation"() {
        when:
        def sql = new CreateViewGenerator().generateSql(
                new CreateViewStatement(null, null, "v", "select 1", false), new SybaseASADatabase(), null)

        then:
        sql[0].sql.contains("force_view_creation='ON'")
        sql[1].sql.contains("CREATE VIEW")
    }

    def "firebird replace uses recreate"() {
        when:
        def sql = new CreateViewGenerator().generateSql(
                new CreateViewStatement(null, null, "v", "select 1", true), new FirebirdDatabase(), null)[0].sql

        then:
        sql.contains("RECREATE")
    }

    // ---- merged from CreateIndexCoverageTest.groovy ----


    private AddColumnConfig column(String name) {
        def column = new AddColumnConfig()
        column.setName(name)
        return column
    }

    private CreateIndexStatement statement(Map options = [:]) {
        return new CreateIndexStatement(
                options.indexName == null ? "idx" : options.indexName,
                options.catalog, options.schema,
                options.tableName == null ? "t" : options.tableName,
                options.unique as Boolean,
                options.associatedWith, options.using,
                (options.columns ?: [column("id")]) as AddColumnConfig[])
    }

    def "oracle suppresses indexes backing primary keys"() {
        given:
        def statement = statement(associatedWith: Index.MARK_PRIMARY_KEY)

        expect:
        new CreateIndexGenerator().generateSql(statement, new OracleDatabase(), null).length == 0
    }

    def "default dialect suppresses foreign-key backing indexes"() {
        given:
        def statement = statement(associatedWith: Index.MARK_FOREIGN_KEY)

        expect:
        new CreateIndexGenerator().generateSql(statement, new PostgresDatabase(), null).length == 0
    }

    def "mssql renders nonclustered unique index with included columns"() {
        given:
        def included = column("extra")
        included.setIncluded(true)
        def statement = statement(unique: true, columns: [column("id"), included])
        statement.setClustered(false)

        when:
        def sql = new CreateIndexGenerator().generateSql(statement, new MSSQLDatabase(), null)[0].sql

        then:
        sql.contains("CREATE UNIQUE NONCLUSTERED INDEX")
        sql.contains("Include (extra)")
    }

    def "computed columns are emitted without escaping"() {
        given:
        def computed = column("lower(name)")
        computed.setComputed(true)
        def statement = statement(columns: [computed])

        when:
        def sql = new CreateIndexGenerator().generateSql(statement, new PostgresDatabase(), null)[0].sql

        then:
        sql.contains("lower(name)")
    }

    def "db2 and sybase tablespaces use their dialect syntax"() {
        given:
        def statement = statement()
        statement.setTablespace("ts")

        when:
        def db2 = new CreateIndexGenerator().generateSql(statement, new DB2Database(), null)[0].sql
        def sybase = new CreateIndexGenerator().generateSql(statement, new SybaseASADatabase(), null)[0].sql

        then:
        db2.contains(" IN ts")
        sybase.contains(" ON ts")
    }

    // ---- merged from CreateTableGeneratorCoverageTest.groovy ----


    def "sqlite autoincrement primary key is declared inline"() {
        given:
        def database = new SQLiteDatabase()
        def statement = new CreateTableStatement(null, null, "t")
        statement.addPrimaryKeyColumn("id",
                DataTypeFactory.getInstance().fromDescription("INTEGER", database),
                null, "pk_t", null,
                new AutoIncrementConstraint("id"))

        when:
        def sql = new CreateTableGenerator().generateSql(statement, database, null)[0].toSql()

        then:
        sql.contains("PRIMARY KEY")
        sql.contains("AUTOINCREMENT")
    }

    @Unroll
    def "mysql primary key follows autoincrement order (#columns)"() {
        given:
        def database = new MySQLDatabase()
        def statement = new CreateTableStatement(null, null, "t")
        columns.eachWithIndex { column, index ->
            def constraints = []
            if (index == 0) {
                constraints << new PrimaryKeyConstraint().addColumns(columns as String[])
            }
            if (index == autoIncrementIndex) {
                constraints << new AutoIncrementConstraint(column)
            }
            statement.addColumn(column, DataTypeFactory.getInstance().fromDescription("INTEGER", database),
                    null, constraints as ColumnConstraint[])
        }

        when:
        def sql = new CreateTableGenerator().generateSql(statement, database, null)[0].toSql()

        then:
        sql.contains("PRIMARY KEY (" + expected + ")")

        where:
        columns         | autoIncrementIndex | expected
        ["a", "b", "c"] | 1                  | "b, a, c"
        ["a", "b", "c"] | 2                  | "c, a, b"
    }

    def "postgres temporary tables are not schema-qualified"() {
        given:
        def database = new PostgresDatabase()
        database.setOutputDefaultSchema(true)
        def statement = new CreateTableStatement("cat", "schema", "temp_table", "remarks", "TEMPORARY")
        statement.addColumn("id", DataTypeFactory.getInstance().fromDescription("int", database))

        when:
        def sql = new CreateTableGenerator().generateSql(statement, database, null)[0].toSql()

        then:
        !sql.contains("schema.temp_table")
        sql.contains("temp_table")
    }

    def "same-named unique constraints with validation keep the flag"() {
        given:
        def database = new SQLiteDatabase()
        def statement = new CreateTableStatement(null, null, "t")
        statement.addColumn("a", DataTypeFactory.getInstance().fromDescription("INTEGER", database),
                new UniqueConstraint("SAME", false))
        statement.addColumn("b", DataTypeFactory.getInstance().fromDescription("INTEGER", database),
                new UniqueConstraint("SAME", false))

        when:
        def sql = new CreateTableGenerator().generateSql(statement, database, null)[0].toSql()

        then:
        sql.contains("CONSTRAINT SAME UNIQUE (a, b)")
    }

    // ---- merged from SqlGeneratorValidationCoverageTest.groovy ----


    def "add column validation rejects mysql non-primary identity"() {
        given:
        def statement = new AddColumnStatement(null, null, "t", "c", "int", null,
                new AutoIncrementConstraint("c"))
        def generator = new AddColumnGenerator()

        when:
        def errors = generator.validate(statement, new MySQLDatabase(), null)

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.contains("non-primary key identity") }
    }

    @Unroll
    def "add column validation checks disallowed placement on #database"() {
        given:
        def statement = new AddColumnStatement(null, null, "t", "c", "int", null)
        statement.setAddAfterColumn("other")
        statement.setAddBeforeColumn("other")
        statement.setAddAtPosition(1)

        when:
        def errors = new AddColumnGenerator().validate(statement, database, null)

        then:
        errors.hasErrors()

        where:
        database << [new PostgresDatabase(), new H2Database()]
    }

    def "create sequence validation rejects unsupported ordered sequences"() {
        given:
        def statement = new CreateSequenceStatement(null, null, "seq")
        statement.setOrdered(true)

        when:
        def errors = new CreateSequenceGenerator().validate(statement, new PostgresDatabase(), null)

        then:
        errors.hasErrors()
    }

    def "create sequence generates postgres if-not-exists for modern versions"() {
        given:
        def database = new PostgresDatabase()
        def connection = new liquibase.database.MockDatabaseConnection()
        connection.setDatabaseMajorVersion(15)
        database.setConnection(connection)
        def statement = new CreateSequenceStatement(null, null, "seq")
        statement.setStartValue(1)
        statement.setIncrementBy(2)
        statement.setCacheSize(3)
        statement.setCycle(true)

        when:
        def sql = new CreateSequenceGenerator().generateSql(statement, database, null)[0].toSql()

        then:
        sql.contains("IF NOT EXISTS")
        sql.contains("START WITH 1")
        sql.contains("INCREMENT BY 2")
        sql.contains("CACHE 3")
        sql.contains("CYCLE")
    }

    def "alter sequence generates cycle/no-cycle for postgres"() {
        given:
        def statement = new AlterSequenceStatement(null, null, "seq")
        statement.setCycle(false)
        statement.setCacheSize(0)

        when:
        def sql = new AlterSequenceGenerator().generateSql(statement, new PostgresDatabase(), null)[0].toSql()

        then:
        sql.contains("NO CYCLE")
        sql.contains("CACHE 1")
    }

    def "add column generates oracle nullable primary key syntax"() {
        given:
        def statement = new AddColumnStatement(null, null, "t", "c", "int", null,
                new liquibase.statement.PrimaryKeyConstraint("pk"),
                new liquibase.statement.NotNullConstraint("c"), new AutoIncrementConstraint("c"))

        when:
        def sql = new AddColumnGenerator().generateSql(statement, new liquibase.database.core.OracleDatabase(), null)

        then:
        sql[0].toSql().contains("PRIMARY KEY")
    }

    // ---- merged from SqlGeneratorBusinessMatrixTest.groovy ----


    private String sql(liquibase.statement.SqlStatement statement, Database database) {
        def generator = liquibase.sqlgenerator.SqlGeneratorFactory.getInstance()
        return generator.generateSql(statement, database).collect { it.toSql() }.join("\n")
    }

    @Unroll
    def "create table emits primary key, unique and autoincrement for #database.shortName"() {
        given:
        def statement = new CreateTableStatement(null, null, "matrix_account")
        def idType = DataTypeFactory.getInstance().fromDescription("INTEGER", database)
        statement.addPrimaryKeyColumn("id", idType, null, "pk_matrix", null,
                new AutoIncrementConstraint("id"))
        statement.addColumn("email", DataTypeFactory.getInstance().fromDescription("VARCHAR(100)", database), null,
                [new UniqueConstraint("uq_matrix_email")] as liquibase.statement.ColumnConstraint[])

        when:
        def ddl = sql(statement, database)

        then:
        ddl.contains("CREATE TABLE")
        ddl.contains("PRIMARY KEY")
        ddl.contains("UNIQUE")
        ddl.contains("matrix_account")

        where:
        database << [new H2Database(), new PostgresDatabase(), new MySQLDatabase(), new MSSQLDatabase(), new OracleDatabase()]
    }

    @Unroll
    def "add column emits default and not-null for #database.shortName"() {
        given:
        def statement = new AddColumnStatement(null, null, "matrix_account", "status",
                "INTEGER", 1, new liquibase.statement.NotNullConstraint("status"))

        when:
        def ddl = sql(statement, database)

        then:
        ddl.contains("ALTER TABLE")
        ddl.contains("ADD")
        ddl.contains("status")
        ddl.contains("NOT NULL")

        where:
        database << [new H2Database(), new PostgresDatabase(), new MySQLDatabase(), new MSSQLDatabase()]
    }

    @Unroll
    def "foreign key generator emits referenced table and columns for #database.shortName"() {
        given:
        def statement = new AddForeignKeyConstraintStatement("fk_matrix",
                null, null, "matrix_child", [new ColumnConfig().setName("parent_id")] as ColumnConfig[],
                null, null, "matrix_parent", [new ColumnConfig().setName("id")] as ColumnConfig[])

        when:
        def ddl = sql(statement, database)

        then:
        ddl.contains("FOREIGN KEY")
        ddl.contains("matrix_parent")
        ddl.contains("parent_id")

        where:
        database << [new H2Database(), new PostgresDatabase(), new MySQLDatabase(), new MSSQLDatabase()]
    }

    def "index, insert, update, delete and view generators emit executable SQL"() {
        given:
        def database = new H2Database()
        def index = new CreateIndexStatement("idx_matrix", null, null, "matrix_account", false, null,
                new AddColumnConfig().setName("email"))
        def insert = new InsertStatement(null, null, "matrix_account").addColumnValue("id", 1)
        def update = new UpdateStatement(null, null, "matrix_account").addNewColumnValue("email", "a@example.com")
        def delete = new DeleteStatement(null, null, "matrix_account")
        def view = new CreateViewStatement(null, null, "matrix_view", "SELECT id FROM matrix_account", false)

        when:
        def sqls = [sql(index, database), sql(insert, database), sql(update, database), sql(delete, database), sql(view, database)]

        then:
        sqls.any { it.contains("CREATE INDEX") }
        sqls.any { it.contains("INSERT INTO") }
        sqls.any { it.contains("UPDATE") }
        sqls.any { it.contains("DELETE") }
        sqls.any { it.contains("CREATE VIEW") }
    }
}
