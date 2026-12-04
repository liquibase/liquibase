package liquibase.diff.output.changelog.core

import liquibase.change.core.AddUniqueConstraintChange
import liquibase.change.core.CreateIndexChange
import liquibase.database.core.H2Database
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Column
import liquibase.structure.core.Index
import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import liquibase.structure.core.UniqueConstraint
import spock.lang.Specification

class MissingGeneratorCoverageTest extends Specification {

    def "missing index produces a create-index change"() {
        given:
        def table = new Table("cat", "schema", "t")
        def index = new Index("idx", "cat", "schema", "t", new Column("id"))
        index.setUnique(true)
        def control = new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)

        when:
        def changes = new MissingIndexChangeGenerator().fixMissing(index, control,
                new H2Database(), new H2Database(), null)

        then:
        changes.length == 1
        changes[0] instanceof CreateIndexChange
        ((CreateIndexChange) changes[0]).tableName == "t"
        ((CreateIndexChange) changes[0]).columns.size() == 1
    }

    def "missing unique constraint produces an add-constraint change"() {
        given:
        def table = new Table("cat", "schema", "t")
        def constraint = new UniqueConstraint()
        constraint.setName("uq")
        constraint.setRelation(table)
        table.getUniqueConstraints().add(constraint)
        def control = new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)

        when:
        def changes = new MissingUniqueConstraintChangeGenerator().fixMissing(constraint, control,
                new H2Database(), new H2Database(), null)

        then:
        changes.length == 1
        changes[0] instanceof AddUniqueConstraintChange
        ((AddUniqueConstraintChange) changes[0]).tableName == "t"
    }

    def "missing unique constraint without a relation produces no change"() {
        given:
        def constraint = new UniqueConstraint()
        constraint.setName("uq")

        expect:
        new MissingUniqueConstraintChangeGenerator().fixMissing(constraint, new DiffOutputControl(),
                new H2Database(), new H2Database(), null) == null
    }
}
