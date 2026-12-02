package liquibase.snapshot.jvm

import liquibase.database.core.H2Database
import liquibase.database.core.PostgresDatabase
import liquibase.snapshot.CachedRow
import spock.lang.Specification
import spock.lang.Unroll

class TableSnapshotReadCoverageTest extends Specification {

    private CachedRow row(Map overrides = [:]) {
        def values = [
                TABLE_NAME: "t",
                TABLE_CAT: "cat",
                TABLE_SCHEM: "schema",
                REMARKS: null,
                TABLESPACE_NAME: null,
                DEFAULT_TABLESPACE: null,
                TEMPORARY: null,
                DURATION: null,
                PARTITION_BY: null
        ]
        values.putAll(overrides)
        return new CachedRow(values)
    }

    def "remarks escapes are normalized"() {
        when:
        def table = new TableSnapshotGenerator().readTable(row(REMARKS: "it''s"), new H2Database())

        then:
        table.remarks == "it's"
    }

    def "default tablespace flag is parsed from metadata"() {
        when:
        def table = new TableSnapshotGenerator().readTable(row(DEFAULT_TABLESPACE: "true"), new H2Database())

        then:
        table.isDefaultTablespace()
    }

    @Unroll
    def "temporary #temporary with #duration gets #attribute=#value"() {
        given:
        def table = new TableSnapshotGenerator().readTable(row(TEMPORARY: temporary, DURATION: duration), new H2Database())

        expect:
        table.getAttribute(attribute, String.class) == value

        where:
        temporary | duration          | attribute   | value
        "Y"       | "SYS\$TRANSACTION" | "duration"  | "ON COMMIT DELETE ROWS"
        "y"       | "sys\$transaction" | "duration"  | "ON COMMIT DELETE ROWS"
        "Y"       | "SYS\$SESSION"     | "duration"  | "ON COMMIT PRESERVE ROWS"
        "N"       | null               | "duration"  | null
    }

    def "postgres partition metadata is preserved"() {
        when:
        def table = new TableSnapshotGenerator().readTable(row(PARTITION_BY: "RANGE (created_at)"), new PostgresDatabase())

        then:
        table.partitionBy == "RANGE (created_at)"
    }
}
