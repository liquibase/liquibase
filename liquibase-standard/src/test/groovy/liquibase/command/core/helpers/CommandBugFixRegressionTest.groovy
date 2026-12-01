package liquibase.command.core.helpers

import liquibase.command.CommandScope
import liquibase.database.core.MockDatabase
import spock.lang.Specification

class CommandBugFixRegressionTest extends Specification {

    def "provided database without a connection does not NPE while logging the url"() {
        given:
        def database = new MockDatabase() {
            @Override
            liquibase.database.DatabaseConnection getConnection() {
                return null
            }
        }
        def scope = new CommandScope("update")
        scope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.DATABASE_ARG, database)

        when:
        def result = new DbUrlConnectionCommandStep().obtainDatabase(scope)

        then:
        result == database
    }
}
