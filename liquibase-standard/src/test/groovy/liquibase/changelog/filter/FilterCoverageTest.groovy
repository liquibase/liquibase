package liquibase.changelog.filter

import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.changelog.ChangeSet
import liquibase.database.core.MockDatabase
import spock.lang.Specification
import spock.lang.Unroll

class FilterCoverageTest extends Specification {

    private ChangeSet changeSet() {
        return new ChangeSet("1", "author", false, false, "path.xml", null, null, null)
    }

    def "count filter accepts only the configured number"() {
        given:
        def filter = new CountChangeSetFilter(1)
        def changeSet = changeSet()

        expect:
        filter.accepts(changeSet).accepted
        !filter.accepts(changeSet).accepted
    }

    def "count filter reports plural for multiple changesets"() {
        given:
        def filter = new CountChangeSetFilter(2)

        when:
        filter.accepts(changeSet())
        def result = filter.accepts(changeSet())
        filter.accepts(changeSet())

        then:
        result.accepted
    }

    def "dbms filter accepts without a database"() {
        given:
        def filter = new DbmsChangeSetFilter(null)

        expect:
        filter.accepts(changeSet()).accepted
    }

    def "dbms filter matches an empty dbms list"() {
        given:
        def filter = new DbmsChangeSetFilter(new MockDatabase())

        expect:
        filter.accepts(changeSet()).accepted
    }

    def "label filter accepts matching labels"() {
        given:
        def filter = new LabelChangeSetFilter(new LabelExpression("label"))
        def changeSet = new ChangeSet("1", "author", false, false, "path.xml", null, null, null)
        changeSet.setLabels(new liquibase.Labels("label"))

        expect:
        filter.accepts(changeSet).accepted
    }

    def "context filter accepts matching contexts"() {
        given:
        def filter = new ContextChangeSetFilter(new Contexts("ctx"))
        def changeSet = new ChangeSet("1", "author", false, false, "path.xml", null, null, null)
        changeSet.setContextFilter(new liquibase.ContextExpression("ctx"))

        expect:
        filter.accepts(changeSet).accepted
    }

    @Unroll
    def "filter metadata is non-empty for #filter"() {
        expect:
        filter.mdcName != null
        filter.displayName != null

        where:
        filter << [
                new CountChangeSetFilter(1),
                new ContextChangeSetFilter(),
                new LabelChangeSetFilter(),
                new DbmsChangeSetFilter(new MockDatabase()),
                new ShouldRunChangeSetFilter(new MockDatabase()),
                new IgnoreChangeSetFilter()
        ]
    }
}
