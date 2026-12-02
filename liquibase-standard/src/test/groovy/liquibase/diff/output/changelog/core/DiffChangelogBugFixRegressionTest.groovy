package liquibase.diff.output.changelog.core

import liquibase.change.core.CreateTableChange
import liquibase.database.core.MockDatabase
import liquibase.diff.output.DiffOutputControl
import liquibase.diff.output.changelog.ChangeGeneratorChain
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Table
import spock.lang.Specification

class DiffChangelogBugFixRegressionTest extends Specification {

    def "missing table handles null auto increment bounds"() {
        given:
        def table = new Table("cat", "schema", "table")
        def column = new Column()
        column.setName("id")
        column.setType(new DataType("int"))
        column.setAutoIncrementInformation(new Column.AutoIncrementInformation(null, null))
        table.addColumn(column)

        when:
        def control = new DiffOutputControl()
                .setIncludeCatalog(true)
                .setIncludeSchema(true)
                .setIncludeTablespace(true)
        def changes = new MissingTableChangeGenerator().fixMissing(
                table, control, new MockDatabase(), new MockDatabase(), new ChangeGeneratorChain(null))

        then:
        noExceptionThrown()
        changes.length == 1
        changes[0] instanceof CreateTableChange
    }
}
