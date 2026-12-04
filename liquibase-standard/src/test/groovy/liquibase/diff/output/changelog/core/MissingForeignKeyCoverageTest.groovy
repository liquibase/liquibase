package liquibase.diff.output.changelog.core

import liquibase.change.core.AddForeignKeyConstraintChange
import liquibase.database.core.H2Database
import liquibase.database.core.MSSQLDatabase
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Column
import liquibase.structure.core.ForeignKey
import liquibase.structure.core.Index
import liquibase.structure.core.Table
import spock.lang.Specification

class MissingForeignKeyCoverageTest extends Specification {

    private ForeignKey foreignKey() {
        def parent = new Table("cat", "schema", "parent")
        def child = new Table("cat", "schema", "child")
        def fk = new ForeignKey("fk")
        fk.setPrimaryKeyTable(parent)
        fk.setForeignKeyTable(child)
        fk.setPrimaryKeyColumns([new Column("id")])
        fk.setForeignKeyColumns([new Column("parent_id")])
        return fk
    }

    def "catalog and schema are propagated when requested"() {
        given:
        def control = new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)

        when:
        def change = new MissingForeignKeyChangeGenerator().fixMissing(foreignKey(), control,
                new H2Database(), new H2Database(), null)[0] as AddForeignKeyConstraintChange

        then:
        change.referencedTableCatalogName == "cat"
        change.referencedTableSchemaName == "schema"
        change.baseTableCatalogName == "cat"
        change.baseTableSchemaName == "schema"
    }

    def "backing index is registered for mssql"() {
        given:
        def fk = foreignKey()
        def index = new Index("idx")
        index.setRelation(fk.getForeignKeyTable())
        fk.setBackingIndex(index)
        def control = new DiffOutputControl()

        when:
        new MissingForeignKeyChangeGenerator().fixMissing(fk, control,
                new H2Database(), new H2Database(), null)

        then:
        control.alreadyHandledMissing(index, new H2Database())
    }
}
