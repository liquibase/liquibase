package liquibase.change.core

import liquibase.GlobalConfiguration
import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Liquibase
import liquibase.Scope
import liquibase.change.AddColumnConfig
import liquibase.change.ColumnConfig
import liquibase.change.ConstraintsConfig
import liquibase.changelog.ChangeLogParameters
import liquibase.changelog.ChangeSet
import liquibase.changelog.DatabaseChangeLog
import liquibase.database.core.H2Database
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.database.jvm.JdbcConnection
import liquibase.parser.core.xml.XMLChangeLogSAXParser
import liquibase.test.JUnitResourceAccessor
import spock.lang.Specification
import spock.lang.Unroll

import java.sql.DriverManager

class CheckConstraintValidationTest extends Specification {

    @Unroll
    def "#changeType.simpleName warns about checkConstraint '#checkConstraint' on #database.shortName with strict=#strict"() {
        given:
        def change = changeType.getConstructor().newInstance()
        change.setTableName("test_table")
        change.addColumn(column(change, "test_col", new ConstraintsConfig().setCheckConstraint(checkConstraint)))

        when:
        def errors
        def warnings
        Scope.child([(GlobalConfiguration.STRICT.key): strict], {
            errors = change.validate(database).errorMessages
            warnings = change.warn(database).messages
        } as Scope.ScopedRunner)

        then:
        warnings == ["constraints.checkConstraint is not supported for column 'test_col' in ${changeName}. " +
                "Use the sql change type with database-specific CHECK constraint SQL, or the addCheckConstraint " +
                "change type in Liquibase Secure on supported databases."]
        errors == (strict ? warnings : [])

        where:
        [changeType, database, checkConstraint, strict] << [[AddColumnChange, CreateTableChange],
                [new H2Database(), new PostgresDatabase(), new MySQLDatabase()],
                ["CHECK (test_col > 0)", "", "   "], [false, true]].combinations()
        changeName = changeType == AddColumnChange ? "addColumn" : "createTable"
    }

    @Unroll
    def "#changeType.simpleName allows columns without checkConstraint with strict=#strict"() {
        given:
        def change = changeType.getConstructor().newInstance()
        change.setTableName("test_table")
        change.addColumn(column(change, "test_col", constraints))

        when:
        def errors
        def warnings
        Scope.child([(GlobalConfiguration.STRICT.key): strict], {
            errors = change.validate(new H2Database())
            warnings = change.warn(new H2Database())
        } as Scope.ScopedRunner)

        then:
        !errors.hasErrors()
        !warnings.hasWarnings()

        where:
        [changeType, constraints, strict] << [[AddColumnChange, CreateTableChange],
                [null, new ConstraintsConfig(), new ConstraintsConfig().setNullable(false).setUnique(true)],
                [false, true]].combinations()
    }

    @Unroll
    def "#changeType.simpleName reports every offending column and preserves existing errors with strict=#strict"() {
        given:
        def change = changeType.getConstructor().newInstance()
        change.addColumn(column(change, "first_col", new ConstraintsConfig().setCheckConstraint("CHECK (first_col > 0)")))
        change.addColumn(column(change, "valid_col", null))
        change.addColumn(column(change, "last_col", new ConstraintsConfig().setCheckConstraint("CHECK (last_col > 0)")))

        when:
        def errors
        def warnings
        Scope.child([(GlobalConfiguration.STRICT.key): strict], {
            errors = change.validate(new H2Database()).errorMessages
            warnings = change.warn(new H2Database()).messages
        } as Scope.ScopedRunner)

        then:
        errors.any { it.contains("tableName is required") }
        errors.count { it.contains("constraints.checkConstraint") } == (strict ? 2 : 0)
        warnings.count { it.contains("constraints.checkConstraint") } == 2
        warnings.any { it.contains("column 'first_col'") }
        warnings.any { it.contains("column 'last_col'") }

        where:
        [changeType, strict] << [[AddColumnChange, CreateTableChange], [false, true]].combinations()
    }

    def "schema-valid XML checkConstraint usage warns without failing default change validation"() {
        given:
        def path = "liquibase/change/core/unsupportedCheckConstraint.xml"
        def changeLog = new XMLChangeLogSAXParser().parse(path, new ChangeLogParameters(), new JUnitResourceAccessor())
        def changes = changeLog.changeSets.collectMany { it.changes }

        expect:
        changes*.class == [CreateTableChange, AddColumnChange]
        changes.every { it.columns[0].constraints.checkConstraint == "CHECK (my_col IN ('FOO', 'BAR', 'BAZ'))" }
        changes.every { change ->
            !change.validate(new H2Database()).hasErrors()
        }
        changes.every { change ->
            def warnings = change.warn(new H2Database()).messages
            warnings.size() == 1 && warnings[0].contains("constraints.checkConstraint is not supported")
        }
    }

    @Unroll
    def "update executes unsupported check constraints with runOnChange=#runOnChange and onValidationFail=#onValidationFail"() {
        given:
        def database = new H2Database()
        database.connection = new JdbcConnection(DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", ""))
        def changeLog = new DatabaseChangeLog("check-constraint-update.xml")
        def create = new CreateTableChange()
        create.tableName = "test_table"
        create.addColumn(column(create, "first_col", new ConstraintsConfig().setCheckConstraint("CHECK (first_col <> '')")))
        def add = new AddColumnChange()
        add.tableName = "test_table"
        add.addColumn(column(add, "second_col", new ConstraintsConfig().setCheckConstraint("CHECK (second_col <> '')")))
        [create, add].eachWithIndex { change, index ->
            def changeSet = new ChangeSet("check-${index}", "test", false, runOnChange,
                    changeLog.filePath, null, null, changeLog)
            changeSet.onValidationFail = onValidationFail
            changeSet.addChange(change)
            changeLog.addChangeSet(changeSet)
        }

        when:
        Scope.child([(GlobalConfiguration.STRICT.key): false], {
            new Liquibase(changeLog, new JUnitResourceAccessor(), database).update(new Contexts(), new LabelExpression())
        } as Scope.ScopedRunner)

        then: "both changes execute rather than being rejected or marked ran"
        def statement = database.connection.underlyingConnection.createStatement()
        try {
            def result = statement.executeQuery("SELECT first_col, second_col FROM test_table")
            assert result.metaData.columnCount == 2
            result.close()
            result = statement.executeQuery("SELECT COUNT(*) FROM DATABASECHANGELOG WHERE EXECTYPE = 'EXECUTED'")
            assert result.next()
            assert result.getInt(1) == 2
            result.close()
        } finally {
            statement.close()
        }

        cleanup:
        database?.close()

        where:
        [runOnChange, onValidationFail] << [[false, true],
                [ChangeSet.ValidationFailOption.HALT, ChangeSet.ValidationFailOption.MARK_RAN]].combinations()
    }

    def "XML onValidationFail MARK_RAN does not skip changes with unsupported check constraints by default"() {
        given:
        def database = new H2Database()
        database.connection = new JdbcConnection(DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", ""))
        def path = "liquibase/change/core/checkConstraintMarkRan.xml"
        def resourceAccessor = new JUnitResourceAccessor()
        def changeLog = new XMLChangeLogSAXParser().parse(path, new ChangeLogParameters(), resourceAccessor)

        expect:
        changeLog.changeSets.every { it.onValidationFail == ChangeSet.ValidationFailOption.MARK_RAN }

        when:
        Scope.child([(GlobalConfiguration.STRICT.key): false], {
            new Liquibase(changeLog, resourceAccessor, database).update(new Contexts(), new LabelExpression())
        } as Scope.ScopedRunner)

        then: "the table and added column exist, rather than the changes merely being marked ran"
        def statement = database.connection.underlyingConnection.createStatement()
        try {
            def result = statement.executeQuery("SELECT first_col, second_col FROM check_constraint_mark_ran")
            assert result.metaData.columnCount == 2
            result.close()
            result = statement.executeQuery("SELECT ID, EXECTYPE FROM DATABASECHANGELOG ORDER BY ORDEREXECUTED")
            assert result.next()
            assert result.getString("ID") == "create-with-check-mark-ran"
            assert result.getString("EXECTYPE") == "EXECUTED"
            assert result.next()
            assert result.getString("ID") == "add-with-check-mark-ran"
            assert result.getString("EXECTYPE") == "EXECUTED"
            assert !result.next()
            result.close()
        } finally {
            statement.close()
        }

        cleanup:
        database?.close()
        resourceAccessor?.close()
    }

    private static ColumnConfig column(def change, String name, ConstraintsConfig constraints) {
        def column = change instanceof AddColumnChange ? new AddColumnConfig() : new ColumnConfig()
        column.setName(name)
        column.setType("varchar(50)")
        column.setConstraints(constraints)
        return column
    }
}