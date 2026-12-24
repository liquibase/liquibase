package liquibase.changelog.filter

import liquibase.TagVersionEnum
import liquibase.changelog.RanChangeSet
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

    def "null tag is reported as a rollback failure with ran changesets in the history"() {
        given: "a non-empty history, so the filter must consult the list"
        def ran = new RanChangeSet("changelog.xml", "1", "author", null, new Date(), "v1",
                null, null, null, null, null, null)

        when:
        new AfterTagChangeSetFilter(null, [ran], TagVersionEnum.NEWEST, null)

        then:
        RollbackFailedException error = thrown()
        error.message.contains("tag 'null'")
    }
}
