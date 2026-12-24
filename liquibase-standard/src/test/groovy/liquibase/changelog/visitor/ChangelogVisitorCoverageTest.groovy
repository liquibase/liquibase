package liquibase.changelog.visitor

import liquibase.changelog.ChangeSet
import liquibase.changelog.DatabaseChangeLog
import liquibase.database.core.MockDatabase
import liquibase.changelog.filter.ChangeSetFilterResult
import spock.lang.Specification

class ChangelogVisitorCoverageTest extends Specification {

    def "status visitor tracks accepted and skipped changesets"() {
        given:
        def visitor = new StatusVisitor(new MockDatabase())
        def changeLog = new DatabaseChangeLog("path.xml")
        def accepted = new ChangeSet("1", "author", false, false, "path.xml", null, null, null)
        def skipped = new ChangeSet("2", "author", false, false, "path.xml", null, null, null)
        def acceptedFilter = new ChangeSetFilterResult(true, "ok", null)
        def skippedFilter = new ChangeSetFilterResult(false, "no", null)

        when:
        visitor.visit(accepted, changeLog, new MockDatabase(), [acceptedFilter] as Set)
        visitor.skipped(skipped, changeLog, new MockDatabase(), [skippedFilter] as Set)

        then:
        visitor.getChangeSetsToRun().collect { it.changeSet } == [accepted]
        visitor.getChangeSetsToSkip().collect { it.changeSet } == [skipped]
        visitor.getStatuses().collect { it.changeSet }.containsAll([accepted, skipped])
    }

    def "default listener forwards lifecycle events"() {
        given:
        def nested = Mock(ChangeExecListener)
        def listener = new DefaultChangeExecListener(nested)
        def changeSet = new ChangeSet("1", "author", false, false, "path.xml", null, null, null)
        def changeLog = new DatabaseChangeLog("path.xml")

        when:
        listener.willRun(changeSet, changeLog, new MockDatabase(), ChangeSet.RunStatus.NOT_RAN)
        listener.ran(changeSet, changeLog, new MockDatabase(), ChangeSet.ExecType.EXECUTED)
        listener.runFailed(changeSet, changeLog, new MockDatabase(), new liquibase.exception.MigrationFailedException(changeSet, "failed"))
        listener.willRollback(changeSet, changeLog, new MockDatabase())
        listener.rolledBack(changeSet, changeLog, new MockDatabase())
        listener.rollbackFailed(changeSet, changeLog, new MockDatabase(), new RuntimeException("failed"))

        then:
        1 * nested.willRun(_, _, _, _)
        1 * nested.ran(_, _, _, _)
        1 * nested.runFailed(_, _, _, _)
        1 * nested.willRollback(_, _, _)
        1 * nested.rolledBack(_, _, _)
        1 * nested.rollbackFailed(_, _, _, _)
    }

    def "default listener reset clears recorded state"() {
        given:
        def listener = new DefaultChangeExecListener()
        def changeSet = new ChangeSet("1", "author", false, false, "path.xml", null, null, null)
        def changeLog = new DatabaseChangeLog("path.xml")
        listener.ran(changeSet, changeLog, new MockDatabase(), ChangeSet.ExecType.EXECUTED)
        listener.runFailed(changeSet, changeLog, new MockDatabase(), new RuntimeException("failed"))

        when:
        listener.reset()

        then:
        listener.deployedChangeSets.isEmpty()
        listener.failedChangeSets.isEmpty()
    }

    def "rollback visitor sends rollback-failed event"() {
        given:
        def listener = Mock(ChangeExecListener)
        def visitor = new RollbackVisitor(new MockDatabase(), listener)
        def changeSet = new ChangeSet("1", "author", false, false, "path.xml", null, null, null)
        def changeLog = new DatabaseChangeLog("path.xml")
        def exception = new RuntimeException("failed")

        when:
        visitor.invokeMethod("fireRollbackFailed", [changeSet, changeLog, new MockDatabase(), exception] as Object[])

        then:
        1 * listener.rollbackFailed(changeSet, changeLog, _, exception)
    }
}
