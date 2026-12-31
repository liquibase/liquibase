
package liquibase.snapshot

import liquibase.database.core.MockDatabase
import liquibase.structure.DatabaseObject
import liquibase.structure.core.Column
import liquibase.structure.core.Index
import liquibase.structure.core.Table
import spock.lang.Specification

class DatabaseSnapshotTest extends Specification {

    private SnapshotControl snapshotControl(database) {
        def control = new SnapshotControl(database)
        control.setSearchNestedObjects(false)
        return control
    }

    private Index makeIndex(String name, Table table) {
        def idx = new Index()
        idx.setName(name)
        idx.setRelation(table)
        def column = new Column("col1")
        column.setRelation(table)
        idx.setColumns([column])
        return idx
    }

    private Index makeForeignKeyExample(Table table) {
        def idx = new Index()
        idx.setRelation(table)
        def column = new Column("col1")
        column.setRelation(table)
        idx.setColumns([column])
        idx.addAssociatedWith(Index.MARK_FOREIGN_KEY)
        return idx
    }

    def "foreignKey marker is not copied when two indexes match the backing example"() {
        given:
        def table = new Table(null, null, "table_name")
        def idx1 = makeIndex("idxName1", table)
        def idx2 = makeIndex("idxName2", table)
        def fkExample = makeForeignKeyExample(table)

        when:
        def database = new MockDatabase()
        new MockDatabaseSnapshot([idx1, idx2] as List<DatabaseObject>, [idx1, idx2, fkExample] as DatabaseObject[], database, snapshotControl(database))

        then:
        !idx1.getAssociatedWith().contains(Index.MARK_FOREIGN_KEY)
        !idx2.getAssociatedWith().contains(Index.MARK_FOREIGN_KEY)
    }

    def "foreignKey marker is cleared when a second matching index is snapshotted after the backing example"() {
        given:
        def table = new Table(null, null, "table_name")
        def idx1 = makeIndex("idxName1", table)
        def idx2 = makeIndex("idxName2", table)
        def fkExample = makeForeignKeyExample(table)

        when:
        def database = new MockDatabase()
        new MockDatabaseSnapshot([idx1, idx2] as List<DatabaseObject>, [fkExample, idx1, idx2] as DatabaseObject[], database, snapshotControl(database))

        then:
        !idx1.getAssociatedWith().contains(Index.MARK_FOREIGN_KEY)
        !idx2.getAssociatedWith().contains(Index.MARK_FOREIGN_KEY)
    }

    def "foreignKey marker is copied when exactly one index matches the backing example"() {
        given:
        def table = new Table(null, null, "table_name")
        def idx1 = makeIndex("idxName1", table)
        def fkExample = makeForeignKeyExample(table)

        when:
        def database = new MockDatabase()
        new MockDatabaseSnapshot([idx1] as List<DatabaseObject>, [idx1, fkExample] as DatabaseObject[], database, snapshotControl(database))

        then:
        idx1.getAssociatedWith().contains(Index.MARK_FOREIGN_KEY)
    }
}
