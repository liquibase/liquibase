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
import liquibase.changelog.FastCheckService
import liquibase.changelog.visitor.ValidatingVisitor
import liquibase.command.CommandScope
import liquibase.command.core.helpers.DatabaseChangelogCommandStep
import liquibase.command.core.helpers.DbUrlConnectionArgumentsCommandStep
import liquibase.database.core.H2Database
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.ValidationFailedException
import liquibase.logging.core.BufferedLogService
import liquibase.parser.core.xml.XMLChangeLogSAXParser
import liquibase.test.JUnitResourceAccessor
import spock.lang.Specification
import spock.lang.Unroll

import java.sql.DriverManager
import java.util.logging.Level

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
        warnings == ["constraints.checkConstraint is not supported for column 'test_col' of table 'test_table' in ${changeName}. " +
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

    @Unroll
    def "#command reports each check constraint warning once with table and changeset context"() {
        given:
        def database = new H2Database()
        database.connection = new JdbcConnection(DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", ""))
        def changeLog = new DatabaseChangeLog("warning-context.xml")
        def create = new CreateTableChange()
        create.tableName = "test_table"
        create.addColumn(column(create, "id", null))
        def createSet = new ChangeSet("create", "test", false, false, changeLog.filePath, null, null, changeLog)
        createSet.addChange(create)
        changeLog.addChangeSet(createSet)
        // Identical warnings on the same table must not collapse across changesets.
        (1..2).each { index ->
            def change = new AddColumnChange()
            change.tableName = "test_table"
            change.addColumn(column(change, "x", new ConstraintsConfig().setCheckConstraint("x > 0")))
            def changeSet = new ChangeSet("add-${index}", "test", false, false, changeLog.filePath, null, null, changeLog)
            changeSet.addChange(change)
            // Use separate tables for execution; validation and SQL generation also cover identical messages.
            if (command == "update" && index == 2) {
                change.tableName = "other_table"
            }
            changeLog.addChangeSet(changeSet)
        }
        if (command == "update") {
            def other = new CreateTableChange()
            other.tableName = "other_table"
            other.addColumn(column(other, "id", null))
            createSet.addChange(other)
        }
        def bufferLog = new BufferedLogService()
        def resourceAccessor = new JUnitResourceAccessor()

        when:
        Scope.child([(GlobalConfiguration.STRICT.key): false, (Scope.Attr.logService.name()): bufferLog], {
            def liquibase = new Liquibase(changeLog, resourceAccessor, database)
            switch (command) {
                case "standalone fast check":
                    Scope.currentScope.getSingleton(FastCheckService).isUpToDateFastCheck(null, database, changeLog, new Contexts(), new LabelExpression())
                    break
                case "validate":
                    new CommandScope("validate")
                            .addArgumentValue(DbUrlConnectionArgumentsCommandStep.DATABASE_ARG, database)
                            .addArgumentValue(DatabaseChangelogCommandStep.CHANGELOG_ARG, changeLog)
                            .execute()
                    break
                case "update":
                    liquibase.update(new Contexts(), new LabelExpression())
                    break
                case "update-sql":
                    liquibase.updateSql(new Contexts(), new LabelExpression(), new StringWriter())
                    break
            }
        } as Scope.ScopedRunner)

        then:
        def warnings = bufferLog.log.findAll { it.level == Level.WARNING && it.message.contains("constraints.checkConstraint") }
        warnings.size() == 2
        (1..2).every { index ->
            warnings.count { it.message.contains("Changeset warning-context.xml::add-${index}::test:") &&
                    it.message.contains("column 'x' of table '") } == 1
        }

        cleanup:
        database?.close()
        resourceAccessor?.close()

        where:
        command << ["validate", "update", "update-sql", "standalone fast check"]
    }

    def "identical column warnings remain distinct across 200 changesets"() {
        given:
        def changeLog = new DatabaseChangeLog("many-warnings.xml")
        def visitor = new ValidatingVisitor([])
        def database = new H2Database()

        when:
        Scope.child([(GlobalConfiguration.STRICT.key): false], {
            (1..200).each { index ->
                def change = new AddColumnChange()
                change.tableName = "test_table"
                change.addColumn(column(change, "x", new ConstraintsConfig().setCheckConstraint("x > 0")))
                def changeSet = new ChangeSet("add-${index}", "test", false, false, changeLog.filePath, null, null, changeLog)
                changeSet.addChange(change)
                visitor.visit(changeSet, changeLog, database, [] as Set)
            }
        } as Scope.ScopedRunner)

        then:
        visitor.validationPassed()
        visitor.warnings.messages.size() == 200
        (1..200).every { index ->
            visitor.warnings.messages.count { it.startsWith("Changeset many-warnings.xml::add-${index}::test:") } == 1
        }
    }

    def "silent repeated validation still rejects unsupported constraints in strict mode"() {
        given:
        def database = new H2Database()
        database.connection = new JdbcConnection(DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", ""))
        def changeLog = new DatabaseChangeLog("strict-check.xml")
        def change = new CreateTableChange()
        change.tableName = "test_table"
        change.addColumn(column(change, "x", new ConstraintsConfig().setCheckConstraint("x > 0")))
        def changeSet = new ChangeSet("create", "test", false, false, changeLog.filePath, null, null, changeLog)
        changeSet.addChange(change)
        changeLog.addChangeSet(changeSet)
        def bufferLog = new BufferedLogService()

        when:
        Scope.child([(GlobalConfiguration.STRICT.key): true, (Scope.Attr.logService.name()): bufferLog], {
            changeLog.validate(database, new Contexts(), new LabelExpression(), false)
        } as Scope.ScopedRunner)

        then:
        def exception = thrown(ValidationFailedException)
        exception.message.contains("constraints.checkConstraint")
        !bufferLog.getLogAsString(Level.WARNING).contains("constraints.checkConstraint")

        cleanup:
        database?.close()
    }

    private static ColumnConfig column(def change, String name, ConstraintsConfig constraints) {
        def column = change instanceof AddColumnChange ? new AddColumnConfig() : new ColumnConfig()
        column.setName(name)
        column.setType("varchar(50)")
        column.setConstraints(constraints)
        return column
    }
}