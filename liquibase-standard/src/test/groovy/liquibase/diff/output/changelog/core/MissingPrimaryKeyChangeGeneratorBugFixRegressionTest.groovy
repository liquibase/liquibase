package liquibase.diff.output.changelog.core

import liquibase.database.core.H2Database
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.PrimaryKey
import spock.lang.Specification

class MissingPrimaryKeyChangeGeneratorBugFixRegressionTest extends Specification {

    def "primary key without a table produces no change"() {
        given:
        def primaryKey = new PrimaryKey()
        primaryKey.setName("pk")

        expect:
        new MissingPrimaryKeyChangeGenerator().fixMissing(primaryKey, new DiffOutputControl(),
                new H2Database(), new H2Database(), null) == null
    }
}
