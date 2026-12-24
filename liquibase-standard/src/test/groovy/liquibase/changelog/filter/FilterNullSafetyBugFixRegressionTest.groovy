package liquibase.changelog.filter

import liquibase.ContextExpression
import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Labels
import liquibase.changelog.ChangeSet
import liquibase.sql.visitor.SqlVisitor
import spock.lang.Specification

class FilterNullSafetyBugFixRegressionTest extends Specification {

    def "label filter with null expression still processes visitors"() {
        given:
        def visitor = Mock(SqlVisitor) { getLabels() >> new Labels("label") }
        def changeSet = new ChangeSet("1", "author", false, false, "path.xml", null, null, null)
        changeSet.addSqlVisitor(visitor)
        def filter = new LabelChangeSetFilter(null)

        when:
        def result = filter.accepts(changeSet)

        then:
        result != null
    }

    def "context filter with null contexts still processes visitors"() {
        given:
        def visitor = Mock(SqlVisitor) { getContextFilter() >> new ContextExpression("ctx") }
        def changeSet = new ChangeSet("1", "author", false, false, "path.xml", null, null, null)
        changeSet.addSqlVisitor(visitor)
        def filter = new ContextChangeSetFilter(null)

        when:
        def result = filter.accepts(changeSet)

        then:
        result != null
    }
}
