package liquibase.changelog

import liquibase.ContextExpression
import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Labels
import spock.lang.Specification
import spock.lang.Unroll

class ChangelogCoreCoverageTest extends Specification {

    private ChangeSet changeSet(String file = "path/changelog.xml") {
        return new ChangeSet("1", "author", false, false, file, null, null, null)
    }

    @Unroll
    def "logical file paths normalize #input"() {
        given:
        def changeLog = new DatabaseChangeLog()
        changeLog.setPhysicalFilePath("physical.xml")
        if (input != null) {
            changeLog.setLogicalFilePath(input)
        }

        expect:
        changeLog.getLogicalFilePath() == expected
        changeLog.getRawLogicalFilePath() == input

        where:
        input                  | expected
        null                   | "physical.xml"
        "dir/logical.xml"      | "dir/logical.xml"
        "\\dir\\logical.xml"   | "dir/logical.xml"
        "/dir/logical.xml"     | "dir/logical.xml"
    }

    def "file path uses logical when present and physical otherwise"() {
        given:
        def changeLog = new DatabaseChangeLog()
        changeLog.setPhysicalFilePath("physical.xml")

        expect:
        changeLog.getFilePath() == "physical.xml"

        when:
        changeLog.setLogicalFilePath("logical.xml")

        then:
        changeLog.getFilePath() == "logical.xml"
    }

    def "change set runWith and stored path accessors handle empty values"() {
        given:
        def changeSet = changeSet("physical.xml")

        expect:
        changeSet.getRunWith() == null
        changeSet.getStoredFilePath() == "physical.xml"

        when:
        changeSet.setRunWith("")
        changeSet.setStoredFilePath("stored.xml")

        then:
        changeSet.getRunWith() == null
        changeSet.getStoredFilePath() == "stored.xml"
    }

    def "change set equality is based on file id and author"() {
        given:
        def first = changeSet()
        def second = changeSet()
        def other = new ChangeSet("2", "author", false, false, "path/changelog.xml", null, null, null)

        expect:
        first == second
        first.hashCode() == second.hashCode()
        first != other
    }

    def "change set execution time tracks start and stop"() {
        given:
        def changeSet = changeSet()

        expect:
        changeSet.getExecutionMilliseconds() == -1

        when:
        def startField = ChangeSet.getDeclaredField("startInstant")
        startField.setAccessible(true)
        startField.set(changeSet, java.time.Instant.now().minusSeconds(1))
        def stopField = ChangeSet.getDeclaredField("stopInstant")
        stopField.setAccessible(true)
        stopField.set(changeSet, java.time.Instant.now())

        then:
        changeSet.getExecutionMilliseconds() >= 0
    }

    def "change log parameters set and get global and local values"() {
        given:
        def parameters = new ChangeLogParameters()
        def changeLog = new DatabaseChangeLog("path.xml")

        when:
        parameters.set("global", "value", new ContextExpression("ctx"), new Labels("label"), "h2")
        parameters.setLocal("local", "value2", changeLog)

        then:
        parameters.getValue("global", changeLog) == "value"
        parameters.getValue("local", changeLog) == "value2"
        parameters.hasValue("global", changeLog)
        !parameters.hasValue("missing", changeLog)
    }

    def "change log parameters expose contexts and labels"() {
        given:
        def parameters = new ChangeLogParameters()
        parameters.setContexts(new Contexts("ctx"))
        parameters.setLabels(new LabelExpression("label"))

        expect:
        parameters.getContexts().toString() == "ctx"
        parameters.getLabels().toString() == "label"
    }
}
