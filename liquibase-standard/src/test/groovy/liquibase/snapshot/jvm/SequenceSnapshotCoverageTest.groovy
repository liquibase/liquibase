package liquibase.snapshot.jvm

import liquibase.database.core.DB2Database
import liquibase.database.core.Db2zDatabase
import liquibase.database.core.DerbyDatabase
import liquibase.database.core.FirebirdDatabase
import liquibase.database.core.H2Database
import liquibase.database.core.HsqlDatabase
import liquibase.database.core.InformixDatabase
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.structure.core.Schema
import spock.lang.Specification
import spock.lang.Unroll

class SequenceSnapshotCoverageTest extends Specification {

    @Unroll
    def "sequence query is generated for #databaseName"() {
        given:
        def schema = new Schema("cat", "schema")
        def generator = new SequenceSnapshotGenerator()

        expect:
        generator.getSelectSequenceStatement(schema, database).sql != null

        where:
        databaseName     | database
        "db2"            | new DB2Database()
        "db2z"           | new Db2zDatabase()
        "derby"          | new DerbyDatabase()
        "firebird"       | new FirebirdDatabase()
        "h2"             | new H2Database()
        "hsql"           | new HsqlDatabase()
        "informix"       | new InformixDatabase()
        "mssql"          | new MSSQLDatabase()
        "oracle"         | new OracleDatabase()
        "postgres"       | new PostgresDatabase()
    }

    def "oracle sequence query uses the default catalog when absent"() {
        given:
        def database = new OracleDatabase()
        database.setDefaultCatalogName("DEFAULT_CAT")

        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema(null, "schema"), database)

        then:
        statement.sql.contains("SEQUENCE_OWNER = ?")
        statement.parameters == ["DEFAULT_CAT"]
    }

    def "postgres sequence query uses current schema when schema is absent"() {
        when:
        def sql = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema(null, null), new PostgresDatabase()).sql

        then:
        sql.contains("current_schema()")
    }

    def "big integer conversion preserves null and values"() {
        given:
        def generator = new SequenceSnapshotGenerator()

        expect:
        generator.toBigInteger(null, new H2Database()) == null
        generator.toBigInteger(42L, new H2Database()) == 42G
    }
}
