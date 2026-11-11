package liquibase.snapshot.jvm

import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.PostgresDatabase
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
                "    COALESCE(CASE WHEN has_sequence_privilege(c.oid, 'SELECT,USAGE') " +
                "      THEN pg_sequence_last_value(c.oid::regclass) END + s.seqincrement, " +
                "      s.seqstart) AS START_VALUE, " +
                "    s.seqincrement AS INCREMENT_BY, " +
                "    pa.attidentity::text AS IDENTITY_KIND " +
                "FROM pg_class c " +
                "    JOIN pg_sequence s on c.oid = s.seqrelid " +
                "    JOIN pg_namespace ns on c.relnamespace = ns.oid " +
                "    JOIN pg_depend d ON c.oid = d.objid " +
                "    JOIN pg_class td ON td.oid = d.refobjid " +
                "    JOIN pg_attribute pa ON  pa.attrelid=td.oid AND pa.attnum=d.refobjsubid " +
                "WHERE c.relkind = 'S' AND d.deptype IN ('a', 'i') AND ns.nspname = '" + expectedSchema + "'"

        where:
        schemaName      | expectedSchema
        "public"        | "public"
        "a'b"           | "a''b"
        "x' OR '1'='1"  | "x'' OR ''1''=''1"
    }

    @Unroll
    def "PostgreSQL attidentity '#identityKind' is read as generation type #expected"() {
        given:
        Map<String, Object> row = [
                SCHEMA_NAME : "public",
                TABLE_NAME  : "t",
                COLUMN_NAME : "id",
                START_VALUE : 5L,
                INCREMENT_BY: 2L,
                IDENTITY_KIND: identityKind
        ]

        when:
        def info = ColumnAutoIncrementService.toAutoIncrementInformation(row)

        then:
        info.generationType == expected
        info.startWith == 5G.toBigInteger()
        info.incrementBy == 2G.toBigInteger()

        where:
        identityKind | expected
        "a"          | "ALWAYS"
        "d"          | "BY DEFAULT"
        ""           | null
        " "          | null
        null         | null
    }

    def "rows without an identity kind (other databases, PostgreSQL before 10) keep the generation type unset"() {
        when:
        def info = ColumnAutoIncrementService.toAutoIncrementInformation([START_VALUE: 1L, INCREMENT_BY: 1L])

        then:
        info.generationType == null
    }
}
