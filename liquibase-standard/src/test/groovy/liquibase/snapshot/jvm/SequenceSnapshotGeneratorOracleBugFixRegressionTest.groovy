package liquibase.snapshot.jvm

import liquibase.database.core.OracleDatabase
import liquibase.structure.core.Schema
import spock.lang.Specification

class SequenceSnapshotGeneratorOracleBugFixRegressionTest extends Specification {

    def "oracle sequence query falls back to the schema owner"() {
        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema(null, "owner"),
                new OracleDatabase())

        then:
        statement.sql.contains("SEQUENCE_OWNER = ?")
        statement.parameters == ["OWNER"]
    }
}
