package liquibase.snapshot.jvm

import liquibase.database.Database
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
import liquibase.statement.SqlStatement
import liquibase.statement.core.RawParameterizedSqlStatement
import liquibase.structure.core.Schema
import spock.lang.Specification
import spock.lang.Unroll

class SequenceSnapshotBehaviorTest extends Specification {

    // ---- merged from SequenceSnapshotGeneratorBugFixRegressionTest.groovy ----


    def "postgres sequence query uses current_schema when schema is absent"() {
        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema(null, null),
                new PostgresDatabase())

        then:
        statement.sql.contains("current_schema()")
        !statement.sql.contains("ns.nspname = 'null'")
    }

    // ---- merged from SequenceSnapshotGeneratorOracleBugFixRegressionTest.groovy ----


    def "oracle sequence query falls back to the schema owner"() {
        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema(null, "owner"),
                new OracleDatabase())

        then:
        statement.sql.contains("SEQUENCE_OWNER = ?")
        statement.parameters == ["OWNER"]
    }

    // ---- merged from SequenceSnapshotOracleCoverageTest.groovy ----


    def "oracle catalog name takes precedence"() {
        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema("cat", "schema"),
                new OracleDatabase())

        then:
        statement.sql.contains("SEQUENCE_OWNER = ?")
        statement.parameters == ["cat"]
    }

    def "oracle default catalog is used when the schema has none"() {
        given:
        def database = new OracleDatabase()
        database.setDefaultCatalogName("default")

        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema(null, "schema"), database)

        then:
        statement.parameters == ["DEFAULT"]
    }

    def "oracle fallback binds an apostrophe safely"() {
        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema(null, "O'BRIEN"),
                new OracleDatabase())

        then:
        statement.parameters == ["O'BRIEN"]
    }

    def "oracle schema is the final fallback"() {
        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema(null, "schema"),
                new OracleDatabase())

        then:
        statement.parameters == ["SCHEMA"]
    }

    // ---- merged from SequenceSnapshotGeneratorTest.groovy ----


    private final static DEFAULT_CATALOG_NAME = "DEFAULT_CATALOG_NAME"
    private final static DEFAULT_SCHEMA_NAME = "public"

    @Unroll
    def "When catalog on changeset is #changesetCatalog, the SEQUENCE_OWNER will be #expectedSequenceOwner"() {
        given:
        SequenceSnapshotGenerator sequenceSnapshotGenerator = new SequenceSnapshotGenerator()
        Database database = Mock(OracleDatabase)
        database.getDefaultCatalogName() >> DEFAULT_CATALOG_NAME
        Schema schema = Mock(Schema)
        schema.getCatalogName() >> changesetCatalog

        when:
        SqlStatement sqlStatement = sequenceSnapshotGenerator.getSelectSequenceStatement(schema, database)
        def parameters = ((RawParameterizedSqlStatement) sqlStatement).getParameters()

        then:
        parameters.size() == 1
        parameters[0] == expectedSequenceOwner

        where:
        changesetCatalog | expectedSequenceOwner
        "ANY_STRING"     | "ANY_STRING"
        ""               | DEFAULT_CATALOG_NAME
        null             | DEFAULT_CATALOG_NAME
    }

    @Unroll
    def "When schema is '#schemaName', the return SQL schema name will be '#expectedSchemaName'"() {
        given:
        SequenceSnapshotGenerator sequenceSnapshotGenerator = new SequenceSnapshotGenerator()
        Database database = Mock(PostgresDatabase)
        database.getDefaultSchemaName() >> DEFAULT_SCHEMA_NAME

        when:
        Schema schema = Mock(Schema)
        schema.getName() >> schemaName

        then:
        SqlStatement sqlStatement = sequenceSnapshotGenerator.getSelectSequenceStatement(schema, database)
        String sql = sqlStatement.toString()
        sql.indexOf(expectedSchemaName) != -1

        where:
        schemaName | expectedSchemaName
        "mySchema"            | "mySchema"
        DEFAULT_SCHEMA_NAME   | DEFAULT_SCHEMA_NAME
        null                  | DEFAULT_SCHEMA_NAME
    }

    // ---- merged from SequenceSnapshotCoverageTest.groovy ----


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
