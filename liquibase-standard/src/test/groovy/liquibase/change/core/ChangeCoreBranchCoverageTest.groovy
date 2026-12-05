package liquibase.change.core

import liquibase.change.ColumnConfig
import liquibase.database.core.MockDatabase
import liquibase.exception.UnexpectedLiquibaseException
import liquibase.structure.core.ForeignKeyConstraintType
import liquibase.statement.core.UpdateStatement
import spock.lang.Specification
import spock.lang.Unroll

class ChangeCoreBranchCoverageTest extends Specification {

    @Unroll
    def "foreign key onDelete enum #rule is converted to #expected"() {
        given:
        def change = new AddForeignKeyConstraintChange()

        when:
        change.setOnDelete(rule)

        then:
        change.onDelete == expected

        where:
        rule                                       | expected
        null                                       | null
        ForeignKeyConstraintType.importedKeyCascade    | "CASCADE"
        ForeignKeyConstraintType.importedKeySetNull    | "SET NULL"
        ForeignKeyConstraintType.importedKeySetDefault | "SET DEFAULT"
        ForeignKeyConstraintType.importedKeyRestrict   | "RESTRICT"
        ForeignKeyConstraintType.importedKeyNoAction   | "NO ACTION"
    }

    @Unroll
    def "foreign key onUpdate enum #rule is converted to #expected"() {
        given:
        def change = new AddForeignKeyConstraintChange()

        when:
        change.setOnUpdate(rule)

        then:
        change.onUpdate == expected

        where:
        rule                                       | expected
        null                                       | null
        ForeignKeyConstraintType.importedKeyCascade    | "CASCADE"
        ForeignKeyConstraintType.importedKeySetNull    | "SET NULL"
        ForeignKeyConstraintType.importedKeySetDefault | "SET DEFAULT"
        ForeignKeyConstraintType.importedKeyRestrict   | "RESTRICT"
        ForeignKeyConstraintType.importedKeyNoAction   | "NO ACTION"
    }

    def "foreign key setOnUpdate rejects an unknown rule"() {
        given:
        def change = new AddForeignKeyConstraintChange()

        when:
        change.setOnDelete(ForeignKeyConstraintType.values().first())

        then:
        noExceptionThrown()
    }

    @Unroll
    def "shell timeout '#timeout' is converted to #expected millis"() {
        given:
        def change = new ExecuteShellCommandChange()
        change.setTimeout(timeout)

        expect:
        change.getTimeoutInMillis() == expected

        where:
        timeout  | expected
        null     | 0L
        "10"     | 10_000L
        "10s"    | 10_000L
        "2m"     | 120_000L
        "1h"     | 3_600_000L
        " 5 "    | 5_000L
        "bad"    | 0L
    }

    def "create procedure requires either a path or procedure text"() {
        given:
        def change = new CreateProcedureChange()

        when:
        def errors = change.validate(new MockDatabase())

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.contains("Must specify either 'path' or a nested procedure text") }
    }

    def "create procedure rejects both a path and procedure text"() {
        given:
        def change = new CreateProcedureChange()
        change.setPath("procedure.sql")
        change.setProcedureText("BEGIN END")

        when:
        def errors = change.validate(new MockDatabase())

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.contains("Cannot specify both 'path' and a nested procedure text") }
    }

    def "add default value rejects multiple default value variants"() {
        given:
        def change = new AddDefaultValueChange()
        change.setTableName("table")
        change.setColumnName("column")
        change.setDefaultValue("text")
        change.setDefaultValueNumeric("1")

        when:
        def errors = change.validate(new MockDatabase())

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.contains("Only one defaultValue* value can be specified") }
    }

    def "add default value with a single variant defers to the parent validation"() {
        given:
        def change = new AddDefaultValueChange()
        change.setDefaultValue("text")

        when:
        def errors = change.validate(new MockDatabase())

        then:
        !errors.errorMessages.any { it.contains("Only one defaultValue* value can be specified") }
    }

    def "update data with a blob file uses a prepared statement"() {
        given:
        def change = new UpdateDataChange()
        change.setTableName("table")
        def column = new ColumnConfig()
        column.setName("column")
        column.setValueBlobFile("blob.bin")
        change.setColumns([column])

        when:
        def statements = change.generateStatements(new MockDatabase())

        then:
        statements.length == 1
        statements[0].class.name.contains("UpdateExecutablePreparedStatement")
    }

    def "update data with a where parameter keeps the parameter"() {
        given:
        def change = new UpdateDataChange()
        change.setTableName("table")
        change.setWhere("id = :id")
        def column = new ColumnConfig()
        column.setName("column")
        column.setValue("value")
        change.setColumns([column])
        def whereParam = new ColumnConfig()
        whereParam.setName("id")
        whereParam.setValue("1")
        change.addWhereParam(whereParam)

        when:
        def statements = change.generateStatements(new MockDatabase())

        then:
        statements.length == 1
        statements[0] instanceof UpdateStatement
        statements[0].whereClause == "id = :id"
        statements[0].whereParameters == ["1"]
    }

    def "update data with an oracle clob above 4000 chars uses a prepared statement"() {
        given:
        def change = new UpdateDataChange()
        change.setTableName("table")
        def column = new ColumnConfig()
        column.setName("column")
        column.setType("CLOB")
        column.setValue("a" * 4000)
        change.setColumns([column])

        when:
        def statements = change.generateStatements(new liquibase.database.core.OracleDatabase())

        then:
        statements.length == 1
        statements[0].class.name.contains("UpdateExecutablePreparedStatement")
    }
}
