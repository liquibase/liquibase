package liquibase.snapshot.jvm

import liquibase.database.core.PostgresDatabase
import spock.lang.Specification

class JdbcSnapshotGeneratorBugFixRegressionTest extends Specification {

    def "postgres quoted identifiers are unescaped, not stripped"() {
        given:
        def generator = new ColumnSnapshotGenerator()

        expect:
        generator.cleanNameFromDatabase('"a""b"', new PostgresDatabase()) == 'a"b'
        generator.cleanNameFromDatabase('"plain"', new PostgresDatabase()) == "plain"
        generator.cleanNameFromDatabase("plain", new PostgresDatabase()) == "plain"
    }
}
