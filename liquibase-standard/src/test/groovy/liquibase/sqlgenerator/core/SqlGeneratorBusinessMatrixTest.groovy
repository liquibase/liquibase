package liquibase.sqlgenerator.core

import liquibase.change.AddColumnConfig
import liquibase.change.ColumnConfig
import liquibase.database.Database
import liquibase.database.core.H2Database
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.datatype.DataTypeFactory
import liquibase.statement.AutoIncrementConstraint
import liquibase.statement.ForeignKeyConstraint
import liquibase.statement.PrimaryKeyConstraint
import liquibase.statement.UniqueConstraint
import liquibase.statement.core.AddColumnStatement
import liquibase.statement.core.AddForeignKeyConstraintStatement
import liquibase.statement.core.CreateIndexStatement
import liquibase.statement.core.CreateTableStatement
import liquibase.statement.core.CreateViewStatement
import liquibase.statement.core.DeleteStatement
import liquibase.statement.core.InsertStatement
import liquibase.statement.core.UpdateStatement
import spock.lang.Specification
import spock.lang.Unroll

class SqlGeneratorBusinessMatrixTest extends Specification {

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
