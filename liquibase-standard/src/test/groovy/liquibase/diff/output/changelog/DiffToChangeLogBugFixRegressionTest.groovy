package liquibase.diff.output.changelog

import liquibase.change.Change
import liquibase.change.core.RawSQLChange
import spock.lang.Specification

class DiffToChangeLogBugFixRegressionTest extends Specification {

    def "separate-change-set check tolerates a raw change without sql"() {
        given:
        def change = new RawSQLChange()
        change.setSql(null)
        def method = DiffToChangeLog.getDeclaredMethod("useSeparateChangeSets", Change[].class)
        method.setAccessible(true)
        def changeLog = new DiffToChangeLog(new liquibase.diff.output.DiffOutputControl())

        when:
        def result = method.invoke(changeLog, (Object) ([change] as Change[]))

        then:
        result == false
    }
}
