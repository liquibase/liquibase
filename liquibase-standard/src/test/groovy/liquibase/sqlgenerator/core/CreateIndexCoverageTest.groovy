package liquibase.sqlgenerator.core

import liquibase.change.AddColumnConfig
import liquibase.database.core.DB2Database
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.database.core.SybaseASADatabase
import liquibase.statement.core.CreateIndexStatement
import liquibase.structure.core.Index
import spock.lang.Specification

class CreateIndexCoverageTest extends Specification {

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

    def "mssql renders clustered unique index with included columns"() {
        given:
        def included = column("extra")
        included.setIncluded(true)
        def statement = statement(unique: true, columns: [column("id"), included])
        statement.setClustered(true)

        when:
        def sql = new CreateIndexGenerator().generateSql(statement, new MSSQLDatabase(), null)[0].sql

        then:
        sql.contains("CREATE UNIQUE CLUSTERED INDEX")
        sql.contains("Include (extra)")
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
}
