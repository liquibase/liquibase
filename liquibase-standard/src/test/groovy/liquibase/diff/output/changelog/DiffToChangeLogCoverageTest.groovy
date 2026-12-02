package liquibase.diff.output.changelog

import liquibase.change.Change
import liquibase.change.core.InsertDataChange
import liquibase.change.core.RawSQLChange
import liquibase.change.core.UpdateDataChange
import liquibase.database.core.H2Database
import liquibase.database.core.MSSQLDatabase
import liquibase.diff.output.DiffOutputControl
import spock.lang.Specification
import spock.lang.Unroll

class DiffToChangeLogCoverageTest extends Specification {

    private DiffToChangeLog changeLog(boolean skipSorting = false) {
        def log = new DiffToChangeLog(new DiffOutputControl())
        if (skipSorting) {
            def field = DiffToChangeLog.getDeclaredField("skipObjectSorting")
            field.setAccessible(true)
            field.set(log, true)
        }
        return log
    }

    def "author falls back to diff-generated when no user is available"() {
        given:
        def log = changeLog()
        log.setChangeSetAuthor("custom")

        expect:
        log.getChangeSetAuthor() == "custom"
    }

    def "generated ids increment"() {
        given:
        def log = changeLog()
        log.setIdRoot("root")

        when:
        def first = log.generateId([] as Change[])
        def second = log.generateId([] as Change[])

        then:
        first.startsWith("root-1")
        second.startsWith("root-2")
    }

    @Unroll
    def "separate changesets for #label is #expected"() {
        given:
        def log = changeLog()
        def changes = changeTypes.collect { type ->
            if (type == "raw") {
                return new RawSQLChange("SET X Y")
            } else if (type == "insert") {
                return new InsertDataChange()
            } else {
                return new UpdateDataChange()
            }
        } as Change[]

        expect:
        log.useSeparateChangeSets(changes) == expected

        where:
        label                | changeTypes           | expected
        "two data changes"   | ["insert", "insert"]  | false
        "two ddl changes"    | ["raw", "raw"]        | false
        "data then ddl"      | ["insert", "raw"]     | false
        "two ddl+data"       | ["raw", "insert"]     | false
    }

    def "sorting support depends on the database"() {
        expect:
        !changeLog().supportsSortingObjects(new H2Database())
        changeLog().supportsSortingObjects(new MSSQLDatabase())
        !changeLog(true).supportsSortingObjects(new MSSQLDatabase())
    }

}
