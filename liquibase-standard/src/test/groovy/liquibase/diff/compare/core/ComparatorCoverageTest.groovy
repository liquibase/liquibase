package liquibase.diff.compare.core

import liquibase.database.Database
import liquibase.diff.compare.DatabaseObjectComparatorChain
import liquibase.structure.core.Column
import liquibase.structure.core.Index
import liquibase.structure.core.PrimaryKey
import liquibase.structure.core.Table
import liquibase.structure.core.UniqueConstraint
import liquibase.structure.core.ForeignKey
import spock.lang.Specification
import spock.lang.Unroll

class ComparatorCoverageTest extends Specification {

    @Unroll
    def "compareObjectNames #name1 vs #name2 is #expected"() {
        given:
        def database = Mock(Database) { isCaseSensitive() >> caseSensitive }

        expect:
        DefaultDatabaseObjectComparator.compareObjectNames(database, name1, name2) == expected

        where:
        name1  | name2  | caseSensitive | expected
        null   | null   | false         | true
        null   | "a"    | false         | false
        "a"    | null   | false         | false
        "A"    | "a"    | false         | true
        "A"    | "a"    | true          | false
        "a"    | "a"    | true          | true
    }

    def "undoCollection unwraps a single matching collection element"() {
        given:
        def comparator = new DefaultDatabaseObjectComparator()
        def element = new Table()
        element.setName("t")

        expect:
        comparator.undoCollection([element], element) == element
        comparator.undoCollection([element], new Index()) == [element]
        comparator.undoCollection([element, element], element) == [element, element]
        comparator.undoCollection(element, element) == element
    }

    @Unroll
    def "table comparator matches #name1 and #name2 as #expected"() {
        given:
        def database = Mock(Database) {
            isCaseSensitive() >> false
            correctObjectName(_, _) >> { String name, Class type -> name }
        }
        def chain = Mock(DatabaseObjectComparatorChain)
        def table1 = new Table()
        table1.setName(name1)
        def table2 = new Table()
        table2.setName(name2)

        expect:
        new TableComparator().isSameObject(table1, table2, database, chain) == expected

        where:
        name1 | name2 | expected
        "T"   | "t"   | true
        "T"   | "U"   | false
    }

    def "priority is returned for every concrete comparator"() {
        expect:
        new ColumnComparator().getPriority(Column.class, null) == liquibase.diff.compare.DatabaseObjectComparator.PRIORITY_TYPE
        new TableComparator().getPriority(Table.class, null) == liquibase.diff.compare.DatabaseObjectComparator.PRIORITY_TYPE
        new PrimaryKeyComparator().getPriority(PrimaryKey.class, null) == liquibase.diff.compare.DatabaseObjectComparator.PRIORITY_TYPE
        new IndexComparator().getPriority(Index.class, null) == liquibase.diff.compare.DatabaseObjectComparator.PRIORITY_TYPE
        new UniqueConstraintComparator().getPriority(UniqueConstraint.class, null) == liquibase.diff.compare.DatabaseObjectComparator.PRIORITY_TYPE
        new ForeignKeyComparator().getPriority(ForeignKey.class, null) == liquibase.diff.compare.DatabaseObjectComparator.PRIORITY_TYPE
        new DefaultDatabaseObjectComparator().getPriority(Table.class, null) == liquibase.diff.compare.DatabaseObjectComparator.PRIORITY_DEFAULT
        new ColumnComparator().getPriority(Table.class, null) == liquibase.diff.compare.DatabaseObjectComparator.PRIORITY_NONE
    }

    def "column hash includes computed and descending markers"() {
        given:
        def chain = Mock(DatabaseObjectComparatorChain)
        def table = new Table()
        table.setName("T")
        def column = new Column("c")
        column.setRelation(table)
        column.setComputed(true)
        column.setDescending(true)

        when:
        def hash = new ColumnComparator().hash(column, null, chain)[0]

        then:
        hash == "c:t:computed:descending"
    }
}
