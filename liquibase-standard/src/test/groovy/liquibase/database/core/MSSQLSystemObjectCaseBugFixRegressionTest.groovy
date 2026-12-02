package liquibase.database.core

import liquibase.structure.core.Table
import liquibase.structure.core.View
import spock.lang.Specification

class MSSQLSystemObjectCaseBugFixRegressionTest extends Specification {

    def "case-sensitive servers do not treat a user SYS schema as system"() {
        given:
        def database = Mock(MSSQLDatabase) { isCaseSensitive() >> true }
        def table = new Table("cat", "SYS", "my_table")

        expect:
        !database.isSystemObject(table)
    }

    def "mssql system schema comparison is case-insensitive"() {
        given:
        def database = new MSSQLDatabase()
        def table = new Table("cat", "SYS", "my_table")
        def view = new View()
        view.setName("objects")
        view.setSchema(new liquibase.structure.core.Schema("cat", "SYS"))

        expect:
        database.isSystemObject(table)
        database.isSystemObject(view)
    }
}
