package liquibase.database.core

import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import liquibase.structure.core.View
import spock.lang.Specification
import spock.lang.Unroll

class MSSQLSystemObjectCoverageTest extends Specification {

    def database = new MSSQLDatabase()

    @Unroll
    def "table in schema #schemaName is system=#expected"() {
        given:
        def table = new Table("cat", schemaName, "my_table")

        expect:
        database.isSystemObject(table) == expected

        where:
        schemaName | expected
        "sys"      | true
        "SYS"      | true
        "custom"   | false
        null       | false
    }

    def "view in sys schema is a system object"() {
        given:
        def view = new View()
        view.setName("my_view")
        view.setSchema(new Schema("cat", "SYS"))

        expect:
        database.isSystemObject(view)
    }

    def "table without a schema is classified by the parent implementation"() {
        given:
        def table = new Table("cat", null, "my_table")

        expect:
        !database.isSystemObject(table)
    }
}
