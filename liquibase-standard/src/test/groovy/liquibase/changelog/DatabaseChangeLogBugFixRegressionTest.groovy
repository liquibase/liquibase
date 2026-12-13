package liquibase.changelog

import spock.lang.Specification

class DatabaseChangeLogBugFixRegressionTest extends Specification {

    def "empty logical file path falls back to the physical path"() {
        given:
        def changeLog = new DatabaseChangeLog()
        changeLog.setPhysicalFilePath("path/to/changelog.xml")
        changeLog.setLogicalFilePath("")

        expect:
        changeLog.getLogicalFilePath() == "path/to/changelog.xml"
        changeLog.getFilePath() == "path/to/changelog.xml"
    }

    def "history rows stored with an empty path still match a changelog with an empty logical path"() {
        given: "a changelog whose empty logical path produced empty-path history rows"
        def changeLog = new DatabaseChangeLog()
        changeLog.setPhysicalFilePath("path/to/changelog.xml")
        changeLog.setLogicalFilePath("")
        def changeSet = new ChangeSet("1", "author", false, false, "path/to/changelog.xml", null, null, changeLog)
        changeLog.addChangeSet(changeSet)
        def ranChangeSet = new RanChangeSet("", "1", "author", null, null, null, null, null, null, null, null, null, null)

        expect:
        changeLog.getChangeSet("", "author", "1") != null
        ranChangeSet.isSameAs(changeSet)
    }

    def "an empty history path does not match a changelog with a real logical path"() {
        given:
        def changeLog = new DatabaseChangeLog()
        changeLog.setPhysicalFilePath("path/to/changelog.xml")
        changeLog.setLogicalFilePath("logical.xml")
        def changeSet = new ChangeSet("1", "author", false, false, "path/to/changelog.xml", null, null, changeLog)
        changeLog.addChangeSet(changeSet)
        def ranChangeSet = new RanChangeSet("", "1", "author", null, null, null, null, null, null, null, null, null, null)

        expect:
        changeLog.getChangeSet("", "author", "1") == null
        !ranChangeSet.isSameAs(changeSet)
    }
    def "an empty history path does not match when the logical path attribute is absent"() {
        given:
        def changeLog = new DatabaseChangeLog()
        changeLog.setPhysicalFilePath("path/to/changelog.xml")
        def changeSet = new ChangeSet("1", "author", false, false, "path/to/changelog.xml", null, null, changeLog)
        changeLog.addChangeSet(changeSet)
        def ranChangeSet = new RanChangeSet("", "1", "author", null, null, null, null, null, null, null, null, null, null)

        expect:
        changeLog.getChangeSet("", "author", "1") == null
        !ranChangeSet.isSameAs(changeSet)
    }

    def "an empty history path does not match a changeset with its own logical path override"() {
        given:
        def changeLog = new DatabaseChangeLog()
        changeLog.setPhysicalFilePath("path/to/changelog.xml")
        changeLog.setLogicalFilePath("")
        def changeSet = new ChangeSet("1", "author", false, false, "path/to/changelog.xml", null, null, changeLog)
        changeSet.setLogicalFilePath("separate.xml")
        changeLog.addChangeSet(changeSet)
        def ranChangeSet = new RanChangeSet("", "1", "author", null, null, null, null, null, null, null, null, null, null)

        expect:
        changeLog.getChangeSet("", "author", "1") == null
        !ranChangeSet.isSameAs(changeSet)
    }
}
