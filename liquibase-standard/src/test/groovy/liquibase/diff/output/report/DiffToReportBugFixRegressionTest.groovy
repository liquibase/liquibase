package liquibase.diff.output.report

import liquibase.diff.DiffResult
import liquibase.diff.compare.CompareControl
import spock.lang.Specification

class DiffToReportBugFixRegressionTest extends Specification {

    def "include-schema check tolerates a null schema comparison array"() {
        given:
        def compareControl = Mock(CompareControl) {
            getSchemaComparisons() >> null
        }
        def diffResult = Mock(DiffResult) {
            getCompareControl() >> compareControl
        }
        def report = new DiffToReport(diffResult, System.out)

        expect:
        !report.getIncludeSchema()
    }
}
