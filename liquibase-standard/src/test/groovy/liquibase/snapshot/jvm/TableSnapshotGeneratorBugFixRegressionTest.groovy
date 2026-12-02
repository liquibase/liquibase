package liquibase.snapshot.jvm

import liquibase.database.core.H2Database
import liquibase.snapshot.CachedRow
import spock.lang.Specification

class TableSnapshotGeneratorBugFixRegressionTest extends Specification {

    def "lowercase temporary table metadata is recognized"() {
        given:
        def row = new CachedRow([
                TABLE_NAME: "t",
                TABLE_CAT: "cat",
                TABLE_SCHEM: "schema",
                REMARKS: null,
                TABLESPACE_NAME: null,
                DEFAULT_TABLESPACE: null,
                TEMPORARY: "y",
                DURATION: "sys\$session"
        ])

        when:
        def table = new TableSnapshotGenerator().readTable(row, new H2Database())

        then:
        table.getAttribute("temporary", String.class) == "GLOBAL"
        table.getAttribute("duration", String.class) == "ON COMMIT PRESERVE ROWS"
    }
}
