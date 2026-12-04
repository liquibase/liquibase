package liquibase.sqlgenerator.core

import liquibase.database.core.H2Database
import liquibase.statement.core.CreateIndexStatement
import spock.lang.Specification

class CreateIndexGeneratorBugFixRegressionTest extends Specification {

    def "create index without columns generates valid sql"() {
        given:
        def statement = new CreateIndexStatement("idx", null, null, "t", false, null, (liquibase.change.AddColumnConfig[]) null)

        when:
        def sql = new CreateIndexGenerator().generateSql(statement, new H2Database(), null)

        then:
        def error = thrown(liquibase.exception.UnexpectedLiquibaseException)
        error.message.contains("does not specify any columns")
    }
}
