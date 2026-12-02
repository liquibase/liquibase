package liquibase.diff.output.changelog.core

import liquibase.database.core.H2Database
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Index
import spock.lang.Specification

class MissingIndexChangeGeneratorBugFixRegressionTest extends Specification {

    def "missing index without a relation produces no change"() {
        given:
        def index = new Index("idx")

        when:
        def changes = new MissingIndexChangeGenerator().fixMissing(index, new DiffOutputControl(),
                new H2Database(), new H2Database(), null)

        then:
        changes.length == 0
    }
}
