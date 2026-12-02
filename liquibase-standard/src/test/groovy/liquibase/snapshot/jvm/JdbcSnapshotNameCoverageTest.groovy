package liquibase.snapshot.jvm

import liquibase.database.core.H2Database
import liquibase.database.core.InformixDatabase
import liquibase.database.core.PostgresDatabase
import spock.lang.Specification
import spock.lang.Unroll

class JdbcSnapshotNameCoverageTest extends Specification {

    def generator = new ColumnSnapshotGenerator()

    @Unroll
    def "clean name handles #label"() {
        expect:
        generator.cleanNameFromDatabase(input, database) == expected

        where:
        label                    | database            | input       | expected
        "null"                   | new H2Database()    | null        | null
        "whitespace"             | new H2Database()    | "  name  "  | "name"
        "informix keeps spaces"  | new InformixDatabase() | " name " | " name "
        "postgres quoted"        | new PostgresDatabase() | '"name"' | "name"
        "postgres escaped quote" | new PostgresDatabase() | '"a""b"' | 'a"b'
        "postgres unquoted"      | new PostgresDatabase() | "name"   | "name"
        "h2 plain"               | new H2Database()    | "name"      | "name"
    }
}
