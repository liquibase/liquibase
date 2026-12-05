package liquibase.change.core

import liquibase.database.core.H2Database
import liquibase.statement.core.RenameColumnStatement
import spock.lang.Specification

class RenameColumnBusinessTest extends Specification {

    def "rename statement carries table, column metadata and remarks"() {
        given:
        def change = new RenameColumnChange()
        change.catalogName = "cat"
        change.schemaName = "app"
        change.tableName = "account"
        change.oldColumnName = "name"
        change.newColumnName = "full_name"
        change.columnDataType = "varchar(200)"
        change.remarks = "display name"

        when:
        def statement = (RenameColumnStatement) change.generateStatements(new H2Database())[0]

        then:
        statement.catalogName == "cat"
        statement.schemaName == "app"
        statement.tableName == "account"
        statement.oldColumnName == "name"
        statement.newColumnName == "full_name"
        statement.columnDataType == "varchar(200)"
        statement.remarks == "display name"
    }

    def "rename inverse swaps old and new names and keeps metadata"() {
        given:
        def change = new RenameColumnChange()
        change.schemaName = "app"
        change.tableName = "account"
        change.oldColumnName = "name"
        change.newColumnName = "full_name"
        change.columnDataType = "varchar(200)"

        when:
        def inverses = change.createInverses()

        then:
        inverses.length == 1
        inverses[0] instanceof RenameColumnChange
        ((RenameColumnChange) inverses[0]).oldColumnName == "full_name"
        ((RenameColumnChange) inverses[0]).newColumnName == "name"
        ((RenameColumnChange) inverses[0]).columnDataType == "varchar(200)"
        ((RenameColumnChange) inverses[0]).schemaName == "app"
    }
}
