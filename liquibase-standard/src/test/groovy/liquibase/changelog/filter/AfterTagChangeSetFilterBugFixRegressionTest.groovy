package liquibase.changelog.filter

import liquibase.TagVersionEnum
import liquibase.exception.RollbackFailedException
import spock.lang.Specification

class AfterTagChangeSetFilterBugFixRegressionTest extends Specification {

    def "null tag is reported as a rollback failure"() {
        when:
        new AfterTagChangeSetFilter(null, [], TagVersionEnum.NEWEST, null)

        then:
        RollbackFailedException error = thrown()
        error.message.contains("tag 'null'")
    }
}
