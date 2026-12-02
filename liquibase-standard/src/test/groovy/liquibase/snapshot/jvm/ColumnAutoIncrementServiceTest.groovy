package liquibase.snapshot.jvm

import liquibase.Scope
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.exception.UnexpectedLiquibaseException
import liquibase.executor.Executor
import liquibase.executor.ExecutorService
import liquibase.snapshot.CachedRow
import liquibase.snapshot.DatabaseSnapshot
import liquibase.structure.core.Column
import spock.lang.Specification
import spock.lang.Unroll

class ColumnAutoIncrementServiceTest extends Specification {

    def "oracle identity metadata enables auto increment"() {
        given:
        def service = new ColumnAutoIncrementService()
        def column = new Column()
        def row = new CachedRow([
                IDENTITY_COLUMN: "YES",
                DEFAULT_ON_NULL: "NO",
                GENERATION_TYPE: "ALWAYS",
                DATA_DEFAULT: 'ISEQ$$_1.NEXTVAL'
        ])

        when:
        service.enableColumnAutoIncrementIfAvailable(column, new OracleDatabase(), row, null, null, null, null)

        then:
        column.autoIncrementInformation != null
        column.autoIncrementInformation.generationType == "ALWAYS"
        column.autoIncrementInformation.defaultOnNull == false
    }

    def "oracle sequence defaults enable auto increment without identity metadata"() {
        given:
        def service = new ColumnAutoIncrementService()
        def column = new Column()
        def row = new CachedRow([DATA_DEFAULT: 'ISEQ$$_1.nextval'])

        when:
        service.enableColumnAutoIncrementIfAvailable(column, new OracleDatabase(), row, null, null, null, null)

        then:
        column.autoIncrementInformation != null
    }

    @Unroll
    def "jdbc IS_AUTOINCREMENT #value sets #expected info"() {
        given:
        def service = new ColumnAutoIncrementService()
        def column = new Column()
        def row = new CachedRow([IS_AUTOINCREMENT: value])

        when:
        service.enableColumnAutoIncrementIfAvailable(column, new MSSQLDatabase(), row, null, null, null, null)

        then:
        (column.autoIncrementInformation != null) == expected

        where:
        value  | expected
        "YES"  | true
        "NO"   | false
        null   | false
        ""     | false
    }

    def "unknown IS_AUTOINCREMENT value is rejected"() {
        given:
        def service = new ColumnAutoIncrementService()
        def column = new Column()
        def row = new CachedRow([IS_AUTOINCREMENT: "MAYBE"])

        when:
        service.enableColumnAutoIncrementIfAvailable(column, new MSSQLDatabase(), row, null, null, null, null)

        then:
        thrown(UnexpectedLiquibaseException)
    }

    @Unroll
    def "postgres auto increment is limited to supported type #type"() {
        given:
        def service = new ColumnAutoIncrementService()
        def column = new Column()
        def row = new CachedRow([IS_AUTOINCREMENT: "YES", TYPE_NAME: type])

        when:
        service.enableColumnAutoIncrementIfAvailable(column, new PostgresDatabase(), row, null, null, null, null)

        then:
        (column.autoIncrementInformation != null) == expected

        where:
        type     | expected
        "int4"   | true
        "serial" | true
        "varchar"| false
    }

    def "mssql identity rows are cached per schema"() {
        given:
        def database = new MSSQLDatabase()
        def executor = Mock(Executor)
        executor.queryForList(_) >> { liquibase.statement.core.RawParameterizedSqlStatement stmt ->
            String schema = stmt.sql.contains("'one'") ? "one" : "two"
            [[SCHEMA_NAME: schema, TABLE_NAME: "t", COLUMN_NAME: "c", START_VALUE: 1L, INCREMENT_BY: 2L]]
        }
        Scope.getCurrentScope().getSingleton(ExecutorService).setExecutor("jdbc", database, executor)
        def service = new ColumnAutoIncrementService()
        def snapshot = Mock(DatabaseSnapshot)

        when:
        def first = service.obtainSequencesInformation(database, new liquibase.structure.core.Schema("cat", "one"), snapshot)

        then:
        first["one.t.c"].startWith == BigInteger.valueOf(1)
        first["one.t.c"].incrementBy == BigInteger.valueOf(2)
    }

    def "unsupported database returns an empty auto increment map"() {
        given:
        def service = new ColumnAutoIncrementService()
        def snapshot = Mock(DatabaseSnapshot)

        expect:
        service.obtainSequencesInformation(new OracleDatabase(), new liquibase.structure.core.Schema("cat", "one"), snapshot).isEmpty()
    }
}
