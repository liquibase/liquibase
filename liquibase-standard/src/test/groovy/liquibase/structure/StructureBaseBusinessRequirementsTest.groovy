package liquibase.structure

import liquibase.database.core.H2Database
import liquibase.diff.compare.CompareControl
import liquibase.structure.core.Column
import liquibase.structure.core.Table
import liquibase.structure.core.UniqueConstraint
import spock.lang.Specification

class StructureBaseBusinessRequirementsTest extends Specification {

    def "database object collection indexes and resolves objects"() {
        given:
        def collection = new DatabaseObjectCollection(new H2Database())
        def table = new Table(null, "PUBLIC", "ACCOUNT")

        when:
        collection.add(table)
        def byExample = collection.get(new Table(null, "PUBLIC", "ACCOUNT"), new CompareControl.SchemaComparison[0])
        def all = collection.get(Table.class)

        then:
        byExample != null
        byExample.name == "ACCOUNT"
        all.size() == 1
        collection.contains(new Table(null, "PUBLIC", "ACCOUNT"), new CompareControl.SchemaComparison[0])
    }

    def "collection does not contain an unrelated object"() {
        given:
        def collection = new DatabaseObjectCollection(new H2Database())
        collection.add(new Table(null, "PUBLIC", "ACCOUNT"))

        expect:
        collection.get(new Table(null, "PUBLIC", "PERSON"), new CompareControl.SchemaComparison[0]) == null
    }

    def "abstract database object keeps snapshot id and arbitrary attributes"() {
        given:
        def table = new Table(null, "PUBLIC", "ACCOUNT")

        when:
        table.setSnapshotId("snap-1")
        table.setAttribute("remarks", "account table")

        then:
        table.snapshotId == "snap-1"
        table.getAttribute("remarks", String.class) == "account table"
        table.getObjectTypeName() == "table"
        table.getAttributes().contains("remarks")
    }

    def "collection exposes serializable fields for known types"() {
        given:
        def collection = new DatabaseObjectCollection(new H2Database())
        collection.add(new Table(null, "PUBLIC", "ACCOUNT"))

        expect:
        collection.getSerializableFields().contains(Table.class.name)
        collection.getSerializableFieldValue(Table.class.name) != null
    }

    def "collection keeps unique constraints that share table and columns but have different names"() {
        given: "the snapshot shape that lost constraints when the hash ignored the name"
        def collection = new DatabaseObjectCollection(new H2Database())
        def first = new UniqueConstraint("uq_a", "cat", "app", "t1", new Column("c1"))
        def second = new UniqueConstraint("uq_b", "cat", "app", "t1", new Column("c1"))

        when:
        collection.add(first)
        collection.add(second)

        then:
        collection.get(UniqueConstraint.class).size() == 2
    }
}
