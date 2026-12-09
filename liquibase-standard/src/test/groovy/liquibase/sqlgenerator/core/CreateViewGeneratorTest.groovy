package liquibase.sqlgenerator.core

import liquibase.database.core.HsqlDatabase
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.sqlgenerator.SqlGeneratorFactory
import liquibase.statement.core.CreateViewStatement
import liquibase.Scope
import spock.lang.Specification
import spock.lang.Unroll

class CreateViewGeneratorTest extends Specification {

    def "creates a view from a sql"() {
        when:
        def selectQuery = "SELECT SYSDATE FROM DUAL"
        def statement = new CreateViewStatement("PUBLIC", "schema", "my_view", selectQuery, false)
        def generators = SqlGeneratorFactory.instance.getGenerators(statement, new OracleDatabase())

        then:
        generators.size() > 0
        generators[0] instanceof CreateViewGenerator

        when:
        def sql = SqlGeneratorFactory.instance.generateSql(statement, new OracleDatabase())

        then:
        sql.length == 1
        sql[0].toString() == "CREATE VIEW PUBLIC.my_view AS " + selectQuery + ";"
    }

    def "creates a replace view from a sql"() {
        when:
        def selectQuery = "SELECT SYSDATE FROM DUAL"
        def statement = new CreateViewStatement("PUBLIC", "schema", "my_view", selectQuery, true)
        def generators = SqlGeneratorFactory.instance.getGenerators(statement, new OracleDatabase())

        then:
        generators.size() > 0
        generators[0] instanceof CreateViewGenerator

        when:
        def sql = SqlGeneratorFactory.instance.generateSql(statement, new OracleDatabase())

        then:
        sql.length == 1
        sql[0].toString() == "CREATE OR REPLACE VIEW PUBLIC.my_view AS " + selectQuery + ";"
    }

    def "replace is added even when a select replace is used"() {
        when:
        def selectQuery = "SELECT REPLACE('The quick brown dog', 'dog', 'fox') FROM DUAL"
        def statement = new CreateViewStatement("PUBLIC", "schem", "my_view", selectQuery, true)
        def generators = SqlGeneratorFactory.instance.getGenerators(statement, new OracleDatabase())

        then:
        generators.size() > 0
        generators[0] instanceof CreateViewGenerator

        when:
        def sql = SqlGeneratorFactory.instance.generateSql(statement, new OracleDatabase())

        then:
        sql.length == 1
        sql[0].toString() == "CREATE OR REPLACE VIEW PUBLIC.my_view AS " + selectQuery + ";"
    }

    def "creates drop view statement for Postgres when replace is true and alwaysDropInsteadOfReplace property is set"() {
        given:
        System.setProperty("liquibase.alwaysDropInsteadOfReplace", alwaysDropInsteadOfReplacePropValue)

        when:
        def selectQuery = "SELECT SYSDATE FROM DUAL"
        def statement = new CreateViewStatement("PUBLIC", "schema", "my_view", selectQuery, true)
        def generators = SqlGeneratorFactory.instance.getGenerators(statement, database)

        then:
        generators.size() > 0
        generators[0] instanceof CreateViewGenerator

        when:
        def sql = SqlGeneratorFactory.instance.generateSql(statement, database)

        then:
        sql.length == expectedNumOfSqlStatements
        if (sql.length == 1) {
            assert sql[0].toString() == "CREATE OR REPLACE VIEW " + viewName + " AS " + selectQuery + ";"
        }
        else {
            assert sql[0].toString() == "DROP VIEW IF EXISTS " + viewName + ";"
            assert sql[1].toString() == "CREATE VIEW " + viewName + " AS " + selectQuery + ";"
        }

        where:
        database | alwaysDropInsteadOfReplacePropValue | expectedNumOfSqlStatements | viewName
        new HsqlDatabase() | "false" | 2 | "\"SCHEMA\".my_view"
        new HsqlDatabase() | "true" | 2 | "\"SCHEMA\".my_view"
        new OracleDatabase() | "false" | 1 | "PUBLIC.my_view"
        new OracleDatabase() | "true" | 1 | "PUBLIC.my_view"
        new PostgresDatabase() | "false" | 1 | "schema.my_view"
        new PostgresDatabase() | "true" | 2 | "schema.my_view"
    }

    def "full definition is used if it contains CREATE OR ALTER"() {
        when:
        def fullDefinition =
"CREATE OR ALTER VIEW dbo.myView AS\nSELECT compvalcol, idxclustercol\nFROM primary_table"

        def statement = new CreateViewStatement("PUBLIC", "schem", "my_view", fullDefinition, true)
        statement.setFullDefinition(true)
        def generators = SqlGeneratorFactory.instance.getGenerators(statement, new MSSQLDatabase())

        then:
        generators.size() > 0
        generators[0] instanceof CreateViewGenerator

        when:
        def sql = SqlGeneratorFactory.instance.generateSql(statement, new MSSQLDatabase())

        then:
        sql.length == 1
        sql[0].toString() == fullDefinition + ";"
    }

    @Unroll
    def "mssql replaceIfExists stub escapes schema [#schemaName] and view [#viewName] for the bracket and the string literal"() {
        when:
        def statement = new CreateViewStatement(null, schemaName, viewName, "SELECT 1 AS one", true)
        def sql = new CreateViewGenerator().generateSql(statement, new MSSQLDatabase(), null)

        then:
        sql.length == 2
        sql[0].toSql() == "IF NOT EXISTS (SELECT * FROM sys.views WHERE object_id = OBJECT_ID(N'" + expectedSchemaSpec + "[" + expectedView + "]'))\n" +
                "    EXEC sp_executesql N'CREATE VIEW " + expectedSchemaSpec + "[" + expectedView + "] AS SELECT " +
                "''This is a code stub which will be replaced by an Alter Statement'' as [code_stub]'"
        sql[1].toSql().startsWith("ALTER VIEW ")

        where:
        schemaName | viewName        | expectedSchemaSpec | expectedView
        "my_sch"   | "my_view"       | "[MY_SCH]."        | "my_view"
        null       | "my_view"       | ""                 | "my_view"
        "my_sch"   | "a'b"           | "[MY_SCH]."        | "a''b"
        "my_sch"   | "a]b"           | "[MY_SCH]."        | "a]]b"
        "s'c]h"    | "my_view"       | "[S''C]]H]."       | "my_view"
        "my_sch"   | "v]'));DROP--'" | "[MY_SCH]."        | "v]]''));DROP--''"
    }

}
