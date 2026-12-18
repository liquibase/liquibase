package liquibase.database.core

import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import liquibase.structure.core.View
import spock.lang.Specification
import spock.lang.Unroll

class MSSQLSystemObjectTest extends Specification {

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

    def "case-sensitive servers do not treat a user SYS schema as system"() {
        given:
        def caseSensitive = Spy(MSSQLDatabase) { isCaseSensitive() >> true }
        def table = new Table("cat", "SYS", "my_table")

        expect:
        !caseSensitive.isSystemObject(table)
    }
}
