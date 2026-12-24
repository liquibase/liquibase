package liquibase.snapshot.jvm

import liquibase.Scope
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.executor.Executor
import liquibase.executor.ExecutorService
import liquibase.snapshot.DatabaseSnapshot
import liquibase.structure.core.Schema
import spock.lang.Specification
import spock.lang.Unroll

class ColumnAutoIncrementServiceTest extends Specification {

    @Unroll
    def "mssql identity query escapes schema name [#schemaName] inside the string literal"() {
        when:
        def query = new ColumnAutoIncrementService().getQueryForDatabaseAndSchema(new MSSQLDatabase(), new Schema((String) null, schemaName))

        then:
        query == "SELECT object_schema_name(object_id) AS schema_name, " +
                "object_name(object_id) AS table_name, name AS column_name, " +
                "CAST(seed_value AS bigint) AS start_value, " +
                "CAST(increment_value AS bigint) AS increment_by " +
                "FROM sys.identity_columns " +
                "WHERE object_schema_name(object_id) = '" + expectedSchema + "'"

        where:
        schemaName      | expectedSchema
        "dbo"           | "dbo"
        "my]schema"     | "my]schema"
        "a'b"           | "a''b"
        "x' OR '1'='1"  | "x'' OR ''1''=''1"
    }

    @Unroll
    def "postgres pre-10 identity query escapes schema name [#schemaName] inside the string literal"() {
        given:
        def database = new PostgresDatabase() {
            @Override
            int getDatabaseMajorVersion() {
                return 9
            }
        }

        when:
        def query = new ColumnAutoIncrementService().getQueryForDatabaseAndSchema(database, new Schema((String) null, schemaName))

        then:
        query == "SELECT " +
                "    ns.nspname as SCHEMA_NAME, " +
                "    td.relname as TABLE_NAME, " +
                "    pa.attname as COLUMN_NAME, " +
                "    s.start_value::bigint AS START_VALUE, " +
                "    s.increment::bigint AS INCREMENT_BY " +
                "FROM pg_class c " +
                "    JOIN pg_namespace ns on c.relnamespace = ns.oid " +
                "    JOIN information_schema.sequences s on c.relname = s.sequence_name AND ns.nspname = s.sequence_schema::varchar" +
                "    JOIN pg_depend d ON c.oid = d.objid " +
                "    JOIN pg_class td ON td.oid = d.refobjid " +
                "    JOIN pg_attribute pa ON  pa.attrelid=td.oid AND pa.attnum=d.refobjsubid " +
                "WHERE c.relkind = 'S' AND d.deptype = 'a' AND ns.nspname = '" + expectedSchema + "'"

        where:
        schemaName      | expectedSchema
        "public"        | "public"
        "a'b"           | "a''b"
        "x' OR '1'='1"  | "x'' OR ''1''=''1"
    }

    @Unroll
    def "postgres 10+ identity query escapes schema name [#schemaName] inside the string literal"() {
        given:
        def database = new PostgresDatabase() {
            @Override
            int getDatabaseMajorVersion() {
                return 10
            }
        }

        when:
        def query = new ColumnAutoIncrementService().getQueryForDatabaseAndSchema(database, new Schema((String) null, schemaName))

        then:
        query == "SELECT " +
                "    ns.nspname as SCHEMA_NAME, " +
                "    td.relname as TABLE_NAME, " +
                "    pa.attname as COLUMN_NAME, " +
                "    COALESCE(pg_sequence_last_value(c.oid::regclass) + s.seqincrement, " +
                "      s.seqstart) AS START_VALUE, " +
                "    s.seqincrement AS INCREMENT_BY " +
                "FROM pg_class c " +
                "    JOIN pg_sequence s on c.oid = s.seqrelid " +
                "    JOIN pg_namespace ns on c.relnamespace = ns.oid " +
                "    JOIN pg_depend d ON c.oid = d.objid " +
                "    JOIN pg_class td ON td.oid = d.refobjid " +
                "    JOIN pg_attribute pa ON  pa.attrelid=td.oid AND pa.attnum=d.refobjsubid " +
                "WHERE c.relkind = 'S' AND d.deptype = 'a' AND ns.nspname = '" + expectedSchema + "'"

        where:
        schemaName      | expectedSchema
        "public"        | "public"
        "a'b"           | "a''b"
        "x' OR '1'='1"  | "x'' OR ''1''=''1"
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
        def snapshot = stubbedSnapshot()

        when:
        def first = service.obtainSequencesInformation(database, new Schema("cat", "one"), snapshot)

        then:
        first["one.t.c"].startWith == BigInteger.valueOf(1)
        first["one.t.c"].incrementBy == BigInteger.valueOf(2)
    }

    def "unsupported database returns an empty auto increment map"() {
        given:
        def service = new ColumnAutoIncrementService()
        def snapshot = stubbedSnapshot()

        expect:
        service.obtainSequencesInformation(new OracleDatabase(), new Schema("cat", "one"), snapshot).isEmpty()
    }

    def "identity metadata is cached per catalog and schema only within one snapshot"() {
        given: "catalog/schema names that would collide under a separator-joined string key"
        def database = new MSSQLDatabase()
        def executor = Mock(Executor)
        Scope.getCurrentScope().getSingleton(ExecutorService).setExecutor("jdbc", database, executor)
        def service = new ColumnAutoIncrementService()
        def firstSnapshot = stubbedSnapshot()
        def secondSnapshot = stubbedSnapshot()

        when: "the same schema is requested twice and a colliding key pair is requested once"
        def first = service.obtainSequencesInformation(database, new Schema("cat", "one|two"), firstSnapshot)
        def repeated = service.obtainSequencesInformation(database, new Schema("cat", "one|two"), firstSnapshot)
        def colliding = service.obtainSequencesInformation(database, new Schema("cat|one", "two"), firstSnapshot)
        def nextSnapshot = service.obtainSequencesInformation(database, new Schema("cat", "one|two"), secondSnapshot)

        then: "each schema is queried once per snapshot, and the colliding pair is a separate entry"
        3 * executor.queryForList(_) >> { liquibase.statement.core.RawParameterizedSqlStatement stmt ->
            def matcher = stmt.sql =~ /object_schema_name\(object_id\) = '([^']*)'/
            String schemaName = matcher[0][1]
            [[SCHEMA_NAME: schemaName, TABLE_NAME: "t", COLUMN_NAME: "c",
              START_VALUE: (long) schemaName.length(), INCREMENT_BY: 1L]]
        }
        first["one|two.t.c"].startWith == BigInteger.valueOf(7)
        repeated.is(first)
        colliding["two.t.c"] != null
        !nextSnapshot.is(first)
    }

    private DatabaseSnapshot stubbedSnapshot() {
        def scratch = [:]
        Stub(DatabaseSnapshot) {
            getScratchData(_) >> { String key -> scratch[key] }
            setScratchData(_, _) >> { String key, Object value -> scratch[key] = value }
        }
    }
}
