package liquibase.diff.output.changelog.core

import liquibase.change.core.CreateTableChange
import liquibase.database.core.H2Database
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Column
import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import spock.lang.Specification

class MissingTableCoverageTest extends Specification {

    def "schema names are copied when requested"() {
        given:
        def table = new Table("cat", "schema", "t")
        def column = new Column("id")
        column.setType(new liquibase.structure.core.DataType("INT"))
        table.addColumn(column)
        def control = new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)

        when:
        def change = new MissingTableChangeGenerator().fixMissing(table, control,
                new H2Database(), new H2Database(), null)[0] as CreateTableChange

        then:
        change.tableName == "t"
        change.catalogName == "cat"
        change.schemaName == "schema"
        change.columns.size() == 1
    }

    def "remarks are propagated"() {
        given:
        def table = new Table("cat", "schema", "t")
        table.setRemarks("remarks")
        table.setTablespace("ts")
        def control = new DiffOutputControl()

        when:
        def change = new MissingTableChangeGenerator().fixMissing(table, control,
                new H2Database(), new H2Database(), null)[0] as CreateTableChange

        then:
        change.remarks == "remarks"
    }
}
