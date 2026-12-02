package liquibase.diff.output.changelog.core

import liquibase.change.core.AddForeignKeyConstraintChange
import liquibase.database.core.H2Database
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Column
import liquibase.structure.core.ForeignKey
import liquibase.structure.core.Table
import spock.lang.Specification

class MissingForeignKeyChangeGeneratorBugFixRegressionTest extends Specification {

    def "foreign key without a backing index is still generated"() {
        given:
        def parent = new Table("cat", "schema", "parent")
        def child = new Table("cat", "schema", "child")
        def fk = new ForeignKey("fk")
        fk.setPrimaryKeyTable(parent)
        fk.setForeignKeyTable(child)
        fk.setPrimaryKeyColumns([new Column("id")])
        fk.setForeignKeyColumns([new Column("parent_id")])

        when:
        def changes = new MissingForeignKeyChangeGenerator().fixMissing(fk, new DiffOutputControl(),
                new H2Database(), new H2Database(), null)

        then:
        changes.length == 1
        changes[0] instanceof AddForeignKeyConstraintChange
    }
}
