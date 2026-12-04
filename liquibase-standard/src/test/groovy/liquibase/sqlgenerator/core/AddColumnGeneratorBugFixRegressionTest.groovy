package liquibase.sqlgenerator.core

import liquibase.database.core.H2Database
import liquibase.exception.UnexpectedLiquibaseException
import liquibase.statement.ForeignKeyConstraint
import liquibase.statement.core.AddColumnStatement
import spock.lang.Specification

class AddColumnGeneratorBugFixRegressionTest extends Specification {

    def "foreign key without references or referenced table does not npe"() {
        given:
        def statement = new AddColumnStatement(null, null, "t", "c", "int", null,
                new ForeignKeyConstraint("fk", null, null, null))

        when:
        def sql = new AddColumnGenerator().generateSql(statement, new H2Database(), null)

        then:
        thrown(UnexpectedLiquibaseException)
    }
}
