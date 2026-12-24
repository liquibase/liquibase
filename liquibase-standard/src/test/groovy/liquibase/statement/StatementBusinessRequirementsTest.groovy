package liquibase.statement

import liquibase.change.ColumnConfig
import liquibase.datatype.DataTypeFactory
import liquibase.database.core.H2Database
import liquibase.statement.core.AddColumnStatement
import liquibase.statement.core.AddForeignKeyConstraintStatement
import liquibase.statement.core.CreateIndexStatement
import liquibase.statement.core.AddPrimaryKeyStatement
import liquibase.statement.core.AddUniqueConstraintStatement
import liquibase.statement.core.CreateSequenceStatement
import liquibase.statement.core.CreateTableStatement
import liquibase.statement.core.DropColumnStatement
import liquibase.statement.core.DropTableStatement
import liquibase.statement.core.RenameTableStatement
import liquibase.statement.core.DeleteStatement
import liquibase.statement.core.InsertStatement
import liquibase.statement.core.RawParameterizedSqlStatement
import liquibase.statement.core.UpdateStatement
import spock.lang.Specification

class StatementBusinessRequirementsTest extends Specification {

    private H2Database database = new H2Database()

    def "create table statement tracks columns, defaults and primary key"() {
        given:
        def statement = new CreateTableStatement(null, "PUBLIC", "ACCOUNT")
        statement.addColumn("name", DataTypeFactory.getInstance().fromDescription("varchar(20)", database), "unknown")
        statement.addPrimaryKeyColumn("id", DataTypeFactory.getInstance().fromDescription("int", database),
                null, "pk_account", null)

        expect:
        statement.tableName == "ACCOUNT"
        statement.columns.contains("id")
        statement.columns.contains("name")
        statement.getDefaultValue("name") == "unknown"
        statement.primaryKeyConstraint != null
        statement.primaryKeyConstraint.columns.contains("id")
    }

    def "insert statement stores column values"() {
        given:
        def statement = new InsertStatement(null, "PUBLIC", "ACCOUNT")
        statement.addColumnValue("id", 1)
        statement.addColumnValue("name", "alice")

        expect:
        statement.columnValues.size() == 2
        statement.getColumnValue("id") == 1
        statement.getColumnValue("name") == "alice"
    }

    def "update and delete statements expose where clauses and parameters"() {
        given:
        def update = new UpdateStatement(null, "PUBLIC", "ACCOUNT")
                .addNewColumnValue("name", "bob")
                .setWhereClause("id = ?")
                .addWhereParameter(1)
                .addWhereColumnName("id")
        def delete = new DeleteStatement(null, "PUBLIC", "ACCOUNT")
                .setWhere("id = ?")
                .addWhereParameter(1)

        expect:
        update.getNewColumnValues().name == "bob"
        update.whereClause == "id = ?"
        update.whereParameters == [1]
        update.whereColumnNames == ["id"]
        delete.where == "id = ?"
        delete.whereParameters == [1]
    }

    def "add column statement supports constraints and defaults"() {
        given:
        def statement = new AddColumnStatement(null, "PUBLIC", "ACCOUNT", "status", "varchar(20)", "new",
                new NotNullConstraint("status"), new UniqueConstraint("uq_status"))

        expect:
        statement.tableName == "ACCOUNT"
        statement.columnName == "status"
        statement.defaultValue == "new"
        statement.isNullable() == false
        statement.isUnique()
        statement.uniqueStatementName == "uq_status"
        !statement.isMultiple()
    }

    def "add column statement supports multiple columns"() {
        given:
        def first = new AddColumnStatement(null, "PUBLIC", "ACCOUNT", "a", "int", null)
        def second = new AddColumnStatement(null, "PUBLIC", "ACCOUNT", "b", "int", null)
        def statement = new AddColumnStatement([first, second])

        expect:
        statement.isMultiple()
        statement.columns.size() == 2
    }

    def "raw parameterized statement keeps parameters and delimiter"() {
        given:
        def statement = new RawParameterizedSqlStatement("SELECT * FROM ACCOUNT WHERE id = ?", 1)
        statement.setEndDelimiter("GO")

        expect:
        statement.sql.contains("ACCOUNT")
        statement.parameters == [1]
        statement.endDelimiter == "GO"
    }

    def "foreign key statement exposes referenced table and cascade rules"() {
        given:
        def statement = new AddForeignKeyConstraintStatement("fk_account",
                null, "PUBLIC", "CHILD", [new ColumnConfig().setName("account_id")] as ColumnConfig[],
                null, "PUBLIC", "ACCOUNT", [new ColumnConfig().setName("id")] as ColumnConfig[])
        statement.setOnDelete("CASCADE")
        statement.setOnUpdate("CASCADE")
        statement.setDeferrable(true)
        statement.setInitiallyDeferred(true)

        expect:
        statement.baseTableName == "CHILD"
        statement.referencedTableName == "ACCOUNT"
        statement.onDelete == "CASCADE"
        statement.onUpdate == "CASCADE"
        statement.deferrable
        statement.initiallyDeferred
    }

    def "sequence statement exposes bounds and flags"() {
        given:
        def statement = new CreateSequenceStatement(null, "PUBLIC", "ACCOUNT_SEQ")
                .setStartValue(10L as BigInteger)
                .setIncrementBy(2L as BigInteger)
                .setMaxValue(100L as BigInteger)
                .setMinValue(1L as BigInteger)
                .setOrdered(true)
                .setCycle(false)
                .setCacheSize(5L as BigInteger)

        expect:
        statement.sequenceName == "ACCOUNT_SEQ"
        statement.startValue == 10L as BigInteger
        statement.incrementBy == 2L as BigInteger
        statement.maxValue == 100L as BigInteger
        statement.minValue == 1L as BigInteger
        statement.ordered
        !statement.cycle
        statement.cacheSize == 5L as BigInteger
    }

    def "unique and primary key statements expose columns and constraint names"() {
        given:
        def columns = [new ColumnConfig().setName("email")] as ColumnConfig[]
        def unique = new AddUniqueConstraintStatement(null, "PUBLIC", "ACCOUNT", columns, "uq_account_email")
        def primary = new AddPrimaryKeyStatement(null, "PUBLIC", "ACCOUNT", columns, "pk_account")

        expect:
        unique.tableName == "ACCOUNT"
        unique.constraintName == "uq_account_email"
        unique.columns.length == 1
        unique.columnNames == "email"
        primary.tableName == "ACCOUNT"
        primary.constraintName == "pk_account"
        primary.columnNames == "email"
    }

    def "drop and rename statements expose table identity"() {
        given:
        def dropColumn = new DropColumnStatement(null, "PUBLIC", "ACCOUNT", "name")
        def multiple = new DropColumnStatement([dropColumn])
        def dropTable = new DropTableStatement(null, "PUBLIC", "ACCOUNT", true)
        def rename = new RenameTableStatement(null, "PUBLIC", "ACCOUNT", "ACCOUNT_NEW")

        expect:
        dropColumn.tableName == "ACCOUNT"
        dropColumn.columnName == "name"
        multiple.columns.size() == 1
        dropTable.tableName == "ACCOUNT"
        dropTable.cascadeConstraints
        rename.oldTableName == "ACCOUNT"
        rename.newTableName == "ACCOUNT_NEW"
    }

    def "create index statement exposes uniqueness and columns"() {
        given:
        def statement = new CreateIndexStatement("idx_account_name", null, "PUBLIC", "ACCOUNT", true, null,
                new liquibase.change.AddColumnConfig().setName("name"))

        expect:
        statement.indexName == "idx_account_name"
        statement.isUnique()
        statement.columns.length == 1
        statement.tableName == "ACCOUNT"
    }
}
