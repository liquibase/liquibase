package liquibase.change.core

import liquibase.change.AddColumnConfig
import liquibase.change.ColumnConfig
import liquibase.change.ConstraintsConfig
import liquibase.changelog.ChangeLogParameters
import liquibase.database.core.H2Database
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.parser.core.xml.XMLChangeLogSAXParser
import liquibase.test.JUnitResourceAccessor
import spock.lang.Specification
import spock.lang.Unroll

class CheckConstraintValidationTest extends Specification {

    @Unroll
    def "#changeType.simpleName rejects checkConstraint '#checkConstraint' on #database.shortName"() {
        given:
        def change = changeType.getConstructor().newInstance()
        change.setTableName("test_table")
        change.addColumn(column(change, "test_col", new ConstraintsConfig().setCheckConstraint(checkConstraint)))

        when:
        def errors = change.validate(database).errorMessages

        then:
        errors.size() == 1
        errors[0] == "constraints.checkConstraint is not supported for column 'test_col' in ${changeName}. " +
                "Use the sql change type with database-specific CHECK constraint SQL, or the addCheckConstraint " +
                "change type in Liquibase Secure on supported databases."

        where:
        [changeType, database, checkConstraint] << [[AddColumnChange, CreateTableChange],
                [new H2Database(), new PostgresDatabase(), new MySQLDatabase()],
                ["CHECK (test_col > 0)", "", "   "]].combinations()
        changeName = changeType == AddColumnChange ? "addColumn" : "createTable"
    }

    @Unroll
    def "#changeType.simpleName allows columns without checkConstraint"() {
        given:
        def change = changeType.getConstructor().newInstance()
        change.setTableName("test_table")
        change.addColumn(column(change, "test_col", constraints))

        expect:
        !change.validate(new H2Database()).hasErrors()

        where:
        [changeType, constraints] << [[AddColumnChange, CreateTableChange],
                [null, new ConstraintsConfig(), new ConstraintsConfig().setNullable(false).setUnique(true)]].combinations()
    }

    @Unroll
    def "#changeType.simpleName reports every offending column and preserves existing errors"() {
        given:
        def change = changeType.getConstructor().newInstance()
        change.addColumn(column(change, "first_col", new ConstraintsConfig().setCheckConstraint("CHECK (first_col > 0)")))
        change.addColumn(column(change, "valid_col", null))
        change.addColumn(column(change, "last_col", new ConstraintsConfig().setCheckConstraint("CHECK (last_col > 0)")))

        when:
        def errors = change.validate(new H2Database()).errorMessages

        then:
        errors.any { it.contains("tableName is required") }
        errors.count { it.contains("constraints.checkConstraint") } == 2
        errors.any { it.contains("column 'first_col'") }
        errors.any { it.contains("column 'last_col'") }

        where:
        changeType << [AddColumnChange, CreateTableChange]
    }

    def "schema-valid XML checkConstraint usage fails change validation"() {
        given:
        def path = "liquibase/change/core/unsupportedCheckConstraint.xml"
        def changeLog = new XMLChangeLogSAXParser().parse(path, new ChangeLogParameters(), new JUnitResourceAccessor())
        def changes = changeLog.changeSets.collectMany { it.changes }

        expect:
        changes*.class == [CreateTableChange, AddColumnChange]
        changes.every { it.columns[0].constraints.checkConstraint == "CHECK (my_col IN ('FOO', 'BAR', 'BAZ'))" }
        changes.every { change ->
            def errors = change.validate(new H2Database()).errorMessages
            errors.size() == 1 && errors[0].contains("constraints.checkConstraint is not supported")
        }
    }

    private static ColumnConfig column(def change, String name, ConstraintsConfig constraints) {
        def column = change instanceof AddColumnChange ? new AddColumnConfig() : new ColumnConfig()
        column.setName(name)
        column.setType("varchar(50)")
        column.setConstraints(constraints)
        return column
    }
}