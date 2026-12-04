package liquibase.snapshot.jvm

import liquibase.database.core.FirebirdDatabase
import liquibase.database.core.H2Database
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.snapshot.CachedRow
import liquibase.structure.core.Catalog
import liquibase.structure.core.Column
import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import spock.lang.Specification
import spock.lang.Unroll

import java.sql.Types

class SnapshotGeneratorCoverageTest extends Specification {

    private Column column() {
        def table = new Table("cat", "schema", "t")
        def column = new Column("c")
        column.setRelation(table)
        return column
    }

    @Unroll
    def "cleanNameFromDatabase handles #databaseName"() {
        given:
        def database = databaseClass.getDeclaredConstructor().newInstance()

        expect:
        new ColumnSnapshotGenerator().cleanNameFromDatabase(input, database) == expected

        where:
        databaseName  | databaseClass    | input     | expected
        "postgres"    | PostgresDatabase | '"a b"'   | "a b"
        "informix"    | liquibase.database.core.InformixDatabase | " a " | " a "
        "firebird"    | FirebirdDatabase | " a "     | "a"
        "null-input"  | H2Database       | null      | null
    }

    def "sequence sql is generated for postgres"() {
        given:
        def schema = new Schema("cat", "schema")

        expect:
        new SequenceSnapshotGenerator().getSelectSequenceStatement(schema, new PostgresDatabase()) != null
    }

    def "catalog default comparison handles original and lower case"() {
        given:
        def generator = new CatalogSnapshotGenerator()
        def database = new H2Database()
        database.setDefaultCatalogName("PUBLIC")

        expect:
        generator.isDefaultCatalog(new Catalog("public"), database)
    }

    def "schema from jdbc info is converted for h2"() {
        expect:
        new SchemaSnapshotGenerator().toCatalogAndSchema("PUBLIC", new H2Database()) != null
    }

    def "firebird blob types are normalized"() {
        given:
        def row = new CachedRow([TYPE_NAME: "BLOB SUB_TYPE 0", DATA_TYPE: Types.BLOB])
        def column = column()

        when:
        def type = new ColumnSnapshotGenerator().readDataType(row, column, new FirebirdDatabase())

        then:
        type.typeName == "BLOB"
    }

    def "mysql json type bypasses size handling"() {
        given:
        def row = new CachedRow([TYPE_NAME: "JSON", DATA_TYPE: Types.VARCHAR])
        def column = column()

        when:
        def type = new ColumnSnapshotGenerator().readDataType(row, column, new MySQLDatabase())

        then:
        type.typeName == "JSON"
    }

    def "postgres array type names are normalized"() {
        given:
        def row = new CachedRow([TYPE_NAME: "_int4", DATA_TYPE: Types.ARRAY])
        def column = column()

        when:
        def type = new ColumnSnapshotGenerator().readDataType(row, column, new PostgresDatabase())

        then:
        type.typeName == "int4[]"
    }
}
