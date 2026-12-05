package liquibase.change.core

import liquibase.database.core.PostgresDatabase
import liquibase.exception.UnexpectedLiquibaseException
import liquibase.statement.core.AddForeignKeyConstraintStatement
import liquibase.structure.core.ForeignKeyConstraintType
import spock.lang.Specification
import spock.lang.Unroll

class AddForeignKeyConstraintBusinessTest extends Specification {

    private AddForeignKeyConstraintChange change() {
        def change = new AddForeignKeyConstraintChange()
        change.constraintName = "fk_account_owner"
        change.baseTableCatalogName = "cat"
        change.baseTableSchemaName = "app"
        change.baseTableName = "account"
        change.baseColumnNames = "owner_id,tenant_id"
        change.referencedTableCatalogName = "cat"
        change.referencedTableSchemaName = "app"
        change.referencedTableName = "person"
        change.referencedColumnNames = "id,tenant_id"
        return change
    }

    def "foreign key statement preserves table, column and validation contract"() {
        given:
        def change = change()
        change.deferrable = true
        change.initiallyDeferred = true
        change.validate = false
        change.onUpdate = "CASCADE"
        change.onDelete = "SET NULL"

        when:
        def statement = (AddForeignKeyConstraintStatement) change.generateStatements(new PostgresDatabase())[0]

        then:
        statement.constraintName == "fk_account_owner"
        statement.baseTableCatalogName == "cat"
        statement.baseTableSchemaName == "app"
        statement.baseTableName == "account"
        statement.baseColumns*.name == ["owner_id", "tenant_id"]
        statement.referencedTableCatalogName == "cat"
        statement.referencedTableSchemaName == "app"
        statement.referencedTableName == "person"
        statement.referencedColumns*.name == ["id", "tenant_id"]
        statement.isDeferrable()
        statement.isInitiallyDeferred()
        !statement.shouldValidate()
        statement.onUpdate == "CASCADE"
        statement.onDelete == "SET NULL"
    }

    def "foreign keys default to validated and non-deferred"() {
        when:
        def statement = (AddForeignKeyConstraintStatement) change().generateStatements(new PostgresDatabase())[0]

        then:
        statement.shouldValidate()
        !statement.isDeferrable()
        !statement.isInitiallyDeferred()
    }

    @Unroll
    def "onDelete rule #rule maps to #expected"() {
        when:
        def change = change()
        change.setOnDelete(rule)

        then:
        change.onDelete == expected

        where:
        rule                                                | expected
        ForeignKeyConstraintType.importedKeyCascade         | "CASCADE"
        ForeignKeyConstraintType.importedKeySetNull         | "SET NULL"
        ForeignKeyConstraintType.importedKeySetDefault      | "SET DEFAULT"
        ForeignKeyConstraintType.importedKeyRestrict        | "RESTRICT"
        ForeignKeyConstraintType.importedKeyNoAction        | "NO ACTION"
    }

    @Unroll
    def "onUpdate rule #rule maps to #expected"() {
        when:
        def change = change()
        change.setOnUpdate(rule)

        then:
        change.onUpdate == expected

        where:
        rule                                                | expected
        ForeignKeyConstraintType.importedKeyCascade         | "CASCADE"
        ForeignKeyConstraintType.importedKeySetNull         | "SET NULL"
        ForeignKeyConstraintType.importedKeySetDefault      | "SET DEFAULT"
        ForeignKeyConstraintType.importedKeyRestrict        | "RESTRICT"
        ForeignKeyConstraintType.importedKeyNoAction        | "NO ACTION"
    }

    def "valid onDelete action does not throw"() {
        when:
        change().setOnDelete(ForeignKeyConstraintType.importedKeyNoAction)

        then:
        noExceptionThrown()
    }

    def "foreign key inverse drops the same constraint"() {
        when:
        def inverses = change().createInverses()

        then:
        inverses.length == 1
        inverses[0] instanceof DropForeignKeyConstraintChange
        ((DropForeignKeyConstraintChange) inverses[0]).baseTableSchemaName == "app"
        ((DropForeignKeyConstraintChange) inverses[0]).baseTableName == "account"
        ((DropForeignKeyConstraintChange) inverses[0]).constraintName == "fk_account_owner"
    }
}
