package liquibase.sqlgenerator.core

import liquibase.database.core.H2Database
import liquibase.statement.core.CreateViewStatement
import spock.lang.Specification

class CreateViewGeneratorBugFixRegressionTest extends Specification {

    def "create view requires a select query"() {
        given:
        def statement = new CreateViewStatement(null, null, "v", null, false)

        when:
        def errors = new CreateViewGenerator().validate(statement, new H2Database(), null)

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.contains("selectQuery") }
    }
}
