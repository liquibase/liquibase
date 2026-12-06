package liquibase.change

import liquibase.change.core.ExecuteShellCommandChange
import liquibase.change.core.LoadDataChange
import liquibase.change.core.OutputChange
import liquibase.database.core.H2Database
import liquibase.statement.core.InsertStatement
import spock.lang.Specification

class ChangeExtendedBusinessRequirementsTest extends Specification {

    private H2Database database = new H2Database()

    def "loadData converts a csv resource into insert statements"() {
        given:
        def change = new LoadDataChange()
        change.setTableName("LOAD_ACCOUNT")
        change.setFile("liquibase/change/load-data.csv")
        change.setSeparator(",")

        when:
        def statements = change.generateStatements(database)

        then:
        statements.length == 2
        statements.every { it instanceof InsertStatement }
        ((InsertStatement) statements[0]).columnValues.size() == 2
        change.getCSVReader() != null
        change.getConfirmationMessage() != null
    }

    def "loadData validation rejects a missing table"() {
        given:
        def change = new LoadDataChange()
        change.setFile("does-not-matter.csv")

        when:
        def errors = change.validate(database)

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.toLowerCase().contains("tablename") }
    }

    def "output change validates target and produces an output statement"() {
        given:
        def change = new OutputChange()
        change.setMessage("hello")
        change.setTarget("STDOUT")

        when:
        def statements = change.generateStatements(database)
        def empty = new OutputChange().validate(database)

        then:
        statements.length == 1
        change.getConfirmationMessage() != null
        empty.hasErrors()
    }

    def "executeShellCommand validates executable and exposes args"() {
        given:
        def change = new ExecuteShellCommandChange()
        change.setExecutable("sh")
        change.addArg("-c")
        change.addArg("echo liquibase")

        expect:
        change.executable == "sh"
        change.args.contains("echo liquibase")
        change.shouldRunOnOs()
        change.generateStatements(database).length == 1

        when:
        def invalid = new ExecuteShellCommandChange().validate(database)

        then:
        invalid != null
    }
}
