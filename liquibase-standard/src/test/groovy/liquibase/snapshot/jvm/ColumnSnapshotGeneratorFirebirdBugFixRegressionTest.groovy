package liquibase.snapshot.jvm

import liquibase.database.core.FirebirdDatabase
import liquibase.snapshot.CachedRow
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Table
import spock.lang.Specification
import spock.lang.Unroll

import java.sql.Types

class ColumnSnapshotGeneratorFirebirdBugFixRegressionTest extends Specification {

    @Unroll
    def "firebird blob subtype #typeName is normalized to #expected"() {
        given:
        def column = new Column("c")
        column.setRelation(new Table("cat", "schema", "t"))
        column.setType(new DataType("BLOB"))
        def row = new CachedRow([TYPE_NAME: typeName, DATA_TYPE: Types.BLOB])

        when:
        def result = new ColumnSnapshotGenerator().readDataType(row, column, new FirebirdDatabase())

        then:
        result.typeName == expected

        where:
        typeName          | expected
        "BLOB SUB_TYPE 0" | "BLOB"
        "blob sub_type 0" | "BLOB"
        "BLOB SUB_TYPE 1" | "CLOB"
    }
}
