package liquibase.snapshot.jvm

import liquibase.database.core.OracleDatabase
import liquibase.structure.core.Schema
import spock.lang.Specification

class SequenceSnapshotOracleCoverageTest extends Specification {

    def "oracle catalog name takes precedence"() {
        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema("cat", "schema"),
                new OracleDatabase())

        then:
        statement.sql.contains("SEQUENCE_OWNER = ?")
        statement.parameters == ["cat"]
    }

    def "oracle default catalog is used when the schema has none"() {
        given:
        def database = new OracleDatabase()
        database.setDefaultCatalogName("default")

        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema(null, "schema"), database)

        then:
        statement.parameters == ["DEFAULT"]
    }

    def "oracle fallback binds an apostrophe safely"() {
        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema(null, "O'BRIEN"),
                new OracleDatabase())

        then:
        statement.parameters == ["O'BRIEN"]
    }

    def "oracle schema is the final fallback"() {
        when:
        def statement = new SequenceSnapshotGenerator().getSelectSequenceStatement(new Schema(null, "schema"),
                new OracleDatabase())

        then:
        statement.parameters == ["SCHEMA"]
    }
}
