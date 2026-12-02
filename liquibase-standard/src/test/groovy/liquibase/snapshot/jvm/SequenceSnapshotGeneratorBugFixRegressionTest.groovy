package liquibase.snapshot.jvm

import liquibase.database.core.PostgresDatabase
import liquibase.structure.core.Schema
import spock.lang.Specification

class SequenceSnapshotGeneratorBugFixRegressionTest extends Specification {

    def "postgres sequence query uses current_schema when schema is absent"() {
        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema(null, null),
                new PostgresDatabase())

        then:
        statement.sql.contains("current_schema()")
        !statement.sql.contains("ns.nspname = 'null'")
    }
}
