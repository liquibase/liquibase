package liquibase.change.core

import liquibase.database.core.H2Database
import spock.lang.Specification

class AddUniqueConstraintBusinessTest extends Specification {

    def "unique constraint statement preserves deferrability, disabled state and index options"() {
        given:
        def change = new AddUniqueConstraintChange()
        change.catalogName = "cat"
        change.schemaName = "app"
        change.tableName = "account"
        change.columnNames = "email,tenant_id"
        change.constraintName = "uq_account_email"
        change.tablespace = "fast"
        change.clustered = true
        change.deferrable = true
        change.initiallyDeferred = true
        change.disabled = true
        change.validate = false
        change.forIndexName = "idx_email"
        change.forIndexSchemaName = "app"
        change.forIndexCatalogName = "cat"

        when:
        def statements = change.generateStatements(new H2Database())
        def statement = (liquibase.statement.core.AddUniqueConstraintStatement) statements[0]

        then:
        statement.constraintName == "uq_account_email"
        statement.catalogName == "cat"
        statement.schemaName == "app"
        statement.tableName == "account"
        statement.columnNames == "email, tenant_id"
        statement.tablespace == "fast"
        statement.clustered
        statement.deferrable
        statement.initiallyDeferred
        statement.disabled
        !statement.shouldValidate()
        statement.forIndexName == "idx_email"
        statement.forIndexSchemaName == "app"
        statement.forIndexCatalogName == "cat"
    }

    def "unique constraint defaults to validated, enabled and non-deferred"() {
        given:
        def change = new AddUniqueConstraintChange()
        change.tableName = "account"
        change.columnNames = "email"
        change.constraintName = "uq_account_email"

        when:
        def statements = change.generateStatements(new H2Database())
        def statement = (liquibase.statement.core.AddUniqueConstraintStatement) statements[0]

        then:
        statement.shouldValidate()
        !statement.isDisabled()
        !statement.isDeferrable()
        !statement.isInitiallyDeferred()
        !statement.isClustered()
    }

    def "unique constraint inverse drops the same schema-qualified constraint"() {
        given:
        def change = new AddUniqueConstraintChange()
        change.schemaName = "app"
        change.tableName = "account"
        change.columnNames = "email"
        change.constraintName = "uq_account_email"

        when:
        def inverses = change.createInverses()

        then:
        inverses.length == 1
        inverses[0] instanceof DropUniqueConstraintChange
        ((DropUniqueConstraintChange) inverses[0]).schemaName == "app"
        ((DropUniqueConstraintChange) inverses[0]).tableName == "account"
        ((DropUniqueConstraintChange) inverses[0]).constraintName == "uq_account_email"
    }
}
