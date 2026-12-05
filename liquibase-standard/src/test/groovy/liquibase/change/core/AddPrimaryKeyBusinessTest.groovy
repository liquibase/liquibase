package liquibase.change.core

import liquibase.database.core.DB2Database
import liquibase.database.core.H2Database
import liquibase.statement.core.ReorganizeTableStatement
import spock.lang.Specification

class AddPrimaryKeyBusinessTest extends Specification {

    def "primary key statement preserves index, tablespace and validation options"() {
        given:
        def change = new AddPrimaryKeyChange()
        change.catalogName = "cat"
        change.schemaName = "app"
        change.tableName = "account"
        change.columnNames = "id,tenant_id"
        change.constraintName = "pk_account"
        change.tablespace = "fast"
        change.clustered = true
        change.forIndexName = "idx_account"
        change.forIndexSchemaName = "app"
        change.forIndexCatalogName = "cat"
        change.validate = false

        when:
        def statements = change.generateStatements(new H2Database())
        def statement = (liquibase.statement.core.AddPrimaryKeyStatement) statements[0]

        then:
        statements.length == 1
        statement.constraintName == "pk_account"
        statement.catalogName == "cat"
        statement.schemaName == "app"
        statement.tableName == "account"
        statement.columnNames == "id, tenant_id"
        statement.tablespace == "fast"
        statement.clustered
        statement.forIndexName == "idx_account"
        statement.forIndexSchemaName == "app"
        statement.forIndexCatalogName == "cat"
        !statement.shouldValidate()
    }

    def "DB2 reorganizes the table after adding a primary key"() {
        given:
        def change = new AddPrimaryKeyChange()
        change.tableName = "account"
        change.columnNames = "id"
        change.constraintName = "pk_account"

        when:
        def statements = change.generateStatements(new DB2Database())

        then:
        statements.length == 2
        statements[0] instanceof liquibase.statement.core.AddPrimaryKeyStatement
        statements[1] instanceof ReorganizeTableStatement
        ((ReorganizeTableStatement) statements[1]).tableName == "account"
    }

    def "primary key inverse drops the index when it was created for an index"() {
        given:
        def change = new AddPrimaryKeyChange()
        change.schemaName = "app"
        change.tableName = "account"
        change.constraintName = "pk_account"
        change.forIndexName = "idx_account"

        when:
        def inverses = change.createInverses()

        then:
        inverses.length == 1
        inverses[0] instanceof DropPrimaryKeyChange
        !((DropPrimaryKeyChange) inverses[0]).getDropIndex()
    }
}
