package liquibase.structure.core

import spock.lang.Specification

class StructureNullSafetyBugFixRegressionTest extends Specification {

    def "foreign key column setters accept null lists"() {
        given:
        def foreignKey = new ForeignKey("fk")

        when:
        foreignKey.setPrimaryKeyColumns(null)
        foreignKey.setForeignKeyColumns(null)

        then:
        foreignKey.primaryKeyColumns == null
        foreignKey.foreignKeyColumns == null
    }

    def "index accepts a null column list and can add the first column"() {
        given:
        def index = new Index("idx")
        def column = new Column("id")

        when:
        index.setColumns(null)
        index.addColumn(column)

        then:
        index.columns == [column]
    }
}
