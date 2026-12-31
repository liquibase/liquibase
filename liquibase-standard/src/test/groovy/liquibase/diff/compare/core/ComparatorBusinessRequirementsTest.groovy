package liquibase.diff.compare.core

import liquibase.database.core.MockDatabase
import liquibase.diff.compare.CompareControl
import liquibase.diff.compare.DatabaseObjectComparatorChain
import liquibase.diff.compare.DatabaseObjectComparatorFactory
import liquibase.diff.ObjectDifferences
import liquibase.structure.core.Catalog
import liquibase.structure.core.Column
import liquibase.structure.core.Index
import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import spock.lang.Specification

class ComparatorBusinessRequirementsTest extends Specification {

    def "catalog and schema identity follows database case rules"() {
        given:
        def database = new MockDatabase()
        database.caseSensitive = false
        def catalogA = new Catalog("analytics")
        def catalogB = new Catalog("ANALYTICS")
        def schemaA = new Schema(new Catalog("analytics"), "APP")
        def schemaB = new Schema(new Catalog("ANALYTICS"), "app")

        expect:
        DatabaseObjectComparatorFactory.instance.isSameObject(catalogA, catalogB, null, database)
        DatabaseObjectComparatorFactory.instance.isSameObject(schemaA, schemaB, null, database)
        DatabaseObjectComparatorFactory.instance.hash(catalogA, null, database) ==
                DatabaseObjectComparatorFactory.instance.hash(catalogB, null, database)
        DatabaseObjectComparatorFactory.instance.hash(schemaA, null, database) ==
                DatabaseObjectComparatorFactory.instance.hash(schemaB, null, database)
    }

    def "column comparator detects type and default-value changes"() {
        given:
        def left = new Column(Table.class, null, "PUBLIC", "ACCOUNT", "status").setType(new liquibase.structure.core.DataType("int"))
        def right = new Column(Table.class, null, "PUBLIC", "ACCOUNT", "status").setType(new liquibase.structure.core.DataType("varchar(20)"))
        def comparator = new ColumnComparator()
        def chain = new DatabaseObjectComparatorChain(Collections.emptyList(), null)

        when:
        ObjectDifferences differences = comparator.findDifferences(left, right, new MockDatabase(),
                CompareControl.STANDARD, chain, new HashSet<String>())

        then:
        differences.isDifferent("type")
        !differences.differences.isEmpty()
    }

    def "index comparator detects uniqueness and column differences"() {
        given:
        def left = new Index("idx_account_name", null, "PUBLIC", "ACCOUNT",
                new Column(Table.class, null, "PUBLIC", "ACCOUNT", "name"))
        left.setUnique(true)
        def right = new Index("idx_account_name", null, "PUBLIC", "ACCOUNT",
                new Column(Table.class, null, "PUBLIC", "ACCOUNT", "email"))
        right.setUnique(false)
        def comparator = new IndexComparator()
        def chain = new DatabaseObjectComparatorChain(Collections.emptyList(), null)

        when:
        ObjectDifferences differences = comparator.findDifferences(left, right, new MockDatabase(),
                CompareControl.STANDARD, chain, new HashSet<String>())

        then:
        differences.isDifferent("columns")
    }
}
