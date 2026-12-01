package liquibase.snapshot.jvm

import liquibase.Scope
import liquibase.database.core.MySQLDatabase
import liquibase.executor.Executor
import liquibase.executor.ExecutorService
import liquibase.snapshot.CachedRow
import liquibase.structure.core.Column
import liquibase.structure.core.Table
import spock.lang.Specification

import java.sql.Types

class ColumnSnapshotGeneratorBugFixRegressionTest extends Specification {

    def "mysql enum lookup falling through null does not npe"() {
        given:
        def database = new MySQLDatabase()
        def executor = Mock(Executor) {
            queryForObject(_, _) >> null
        }
        Scope.getCurrentScope().getSingleton(ExecutorService).setExecutor("jdbc", database, executor)
        def table = new Table("cat", "schema", "t")
        def column = new Column("c")
        column.setRelation(table)
        def row = new CachedRow([
                TYPE_NAME: "ENUM",
                DATA_TYPE: Types.VARCHAR,
                COLUMN_SIZE: 10,
                DECIMAL_DIGITS: 0
        ])

        when:
        def type = new ColumnSnapshotGenerator().readDataType(row, column, database)

        then:
        noExceptionThrown()
        type.typeName == "ENUM"
    }
}
