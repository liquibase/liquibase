package liquibase.sqlgenerator.core

import liquibase.database.core.MySQLDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.database.core.SQLiteDatabase
import liquibase.datatype.DataTypeFactory
import liquibase.statement.AutoIncrementConstraint
import liquibase.statement.ColumnConstraint
import liquibase.statement.PrimaryKeyConstraint
import liquibase.statement.UniqueConstraint
import liquibase.statement.core.CreateTableStatement
import spock.lang.Specification
import spock.lang.Unroll

class CreateTableGeneratorCoverageTest extends Specification {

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
}
