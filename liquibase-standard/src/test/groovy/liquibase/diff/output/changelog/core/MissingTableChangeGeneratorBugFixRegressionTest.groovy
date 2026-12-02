package liquibase.diff.output.changelog.core

import liquibase.change.core.CreateTableChange
import liquibase.database.core.H2Database
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Table
import spock.lang.Specification

class MissingTableChangeGeneratorBugFixRegressionTest extends Specification {

    def "table without a schema still generates a create-table change"() {
        given:
        def table = new Table().setName("t")
        def control = new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)

        when:
        def changes = new MissingTableChangeGenerator().fixMissing(table, control,
                new H2Database(), new H2Database(), null)

        then:
        changes.length == 1
        changes[0] instanceof CreateTableChange
        ((CreateTableChange) changes[0]).tableName == "t"
    }
}
