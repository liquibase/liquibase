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
}
