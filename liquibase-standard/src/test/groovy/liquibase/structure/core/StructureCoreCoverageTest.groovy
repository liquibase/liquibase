package liquibase.structure.core

import spock.lang.Specification
import spock.lang.Unroll

class StructureCoreCoverageTest extends Specification {

    def "index constructor sets relation and columns"() {
        given:
        def column = new Column("id")

        when:
        def index = new Index("idx", "cat", "schema", "table", column)

        then:
        index.name == "idx"
        index.relation.name == "table"
        index.columns == [column]
        column.relation == index.relation
    }

    def "index relation propagates to columns without relations"() {
        given:
        def table = new Table("cat", "schema", "table")
        def column = new Column("id")
        def index = new Index("idx")
        index.setColumns([column])

        when:
        index.setRelation(table)

        then:
        column.relation == table
    }

    def "index compareTo orders by relation and then name"() {
        given:
        def first = new Index("a", null, null, "t")
        def second = new Index("b", null, null, "t")
        def otherTable = new Index("a", null, null, "u")

        expect:
        first.compareTo(second) < 0
        first.compareTo(otherTable) != 0
        first.compareTo(first) == 0
    }

    def "foreign key constructor and columns are wired"() {
        given:
        def base = new Column("id")
        def foreignKey = new ForeignKey("fk", "cat", "schema", "table", base)

        expect:
        foreignKey.name == "fk"
        foreignKey.foreignKeyTable.name == "table"
        foreignKey.foreignKeyColumns == [base]
        foreignKey.containingObjects.contains(base)
    }

    def "foreign key addPrimaryKeyColumn initializes relation"() {
        given:
        def primaryTable = new Table("cat", "schema", "pt")
        def column = new Column("id")
        def foreignKey = new ForeignKey("fk")
        foreignKey.setPrimaryKeyTable(primaryTable)
        foreignKey.setPrimaryKeyColumns([])

        when:
        foreignKey.addPrimaryKeyColumn(column)

        then:
        foreignKey.primaryKeyColumns == [column]
        column.relation == primaryTable
    }

    def "column accessors round-trip"() {
        given:
        def table = new Table("cat", "schema", "t")
        def column = new Column("c")

        when:
        column.setRelation(table)
        column.setDescending(true)
        column.setComputed(true)

        then:
        column.relation == table
        column.descending
        column.computed
    }

    @Unroll
    def "schema toString handles default and named schemas (#defaulted)"() {
        given:
        def schema = new Schema("cat", "s")
        schema.setDefault(defaulted)

        expect:
        schema.toString() != null
        schema.isDefault() == defaulted

        where:
        defaulted << [true, false]
    }
}
