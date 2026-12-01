package liquibase.database.core

import spock.lang.Specification

class DatabaseBugFixRegressionTest extends Specification {

    def "mssql data type escaping is null-safe"() {
        given:
        def database = new MSSQLDatabase()

        expect:
        database.escapeDataTypeName(null) == null
        database.unescapeDataTypeName(null) == null
        database.escapeDataTypeName("int") == "int"
        database.unescapeDataTypeName("int") == "int"
    }
}
