package liquibase.command.core

import liquibase.exception.LiquibaseException
import spock.lang.Specification
import spock.lang.Unroll

class ExecuteSqlCommandStepBusinessTest extends Specification {

    def "SQL string is returned unchanged"() {
        expect:
        ExecuteSqlCommandStep.getSqlFromSource("select * from account", null) == "select * from account"
        ExecuteSqlCommandStep.getSqlFromSource(null, null) == null
    }

    def "missing SQL file is reported with its path"() {
        when:
        ExecuteSqlCommandStep.getSqlFromSource(null, "liquibase/change/core/does-not-exist.sql")

        then:
        def error = thrown(LiquibaseException)
        error.message.contains("does-not-exist.sql")
    }

    @Unroll
    def "explicit delimiter #delimiter is returned unchanged"() {
        expect:
        ExecuteSqlCommandStep.getEndDelimiter(delimiter) == delimiter

        where:
        delimiter << [";", "GO", '$$']
    }


}
