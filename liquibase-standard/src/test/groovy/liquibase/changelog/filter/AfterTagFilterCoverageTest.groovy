package liquibase.changelog.filter

import liquibase.TagVersionEnum
import liquibase.changelog.ChangeSet
import liquibase.changelog.RanChangeSet
import liquibase.exception.RollbackFailedException
import spock.lang.Specification

class AfterTagFilterCoverageTest extends Specification {

    private ChangeSet changeSet(String id) {
        return new ChangeSet(id, "author", false, false, "path.xml", null, null, null)
    }

    private RanChangeSet ran(String id, String tag = null) {
        return new RanChangeSet("path.xml", id, "author", null, new Date(), tag, null, null, null, null, null, null)
    }

    def "newest tag filters changes after the tag"() {
        given:
        def changes = [ran("1"), ran("2", "tag1"), ran("3")]

        when:
        def filter = new AfterTagChangeSetFilter("tag1", changes, TagVersionEnum.NEWEST)

        then:
        filter.accepts(changeSet("3")).accepted
        !filter.accepts(changeSet("1")).accepted
    }

    def "missing tag raises a rollback error"() {
        when:
        new AfterTagChangeSetFilter("missing", [ran("1")], TagVersionEnum.NEWEST)

        then:
        thrown(RollbackFailedException)
    }

    def "oldest version with no matching tag raises a rollback error"() {
        when:
        new AfterTagChangeSetFilter("missing", [ran("1")], TagVersionEnum.OLDEST)

        then:
        thrown(RollbackFailedException)
    }
}
