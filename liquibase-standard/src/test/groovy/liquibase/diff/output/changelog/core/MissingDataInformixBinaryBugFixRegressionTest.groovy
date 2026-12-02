package liquibase.diff.output.changelog.core

import liquibase.change.core.InsertDataChange
import liquibase.database.core.InformixDatabase
import liquibase.database.jvm.JdbcConnection
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Data
import liquibase.structure.core.Table
import spock.lang.Specification

import java.sql.ResultSet
import java.sql.ResultSetMetaData
import java.sql.Statement

class MissingDataInformixBinaryBugFixRegressionTest extends Specification {

    def "informix binary values stay as values, not computed placeholders"() {
        given:
        def table = new Table("cat", "schema", "t")
        def data = new Data().setTable(table)
        def metadata = Mock(ResultSetMetaData) {
            getColumnCount() >> 1
            getColumnName(1) >> "payload"
        }
        def resultSet = Mock(ResultSet) {
            getMetaData() >> metadata
            next() >>> [true, false]
            getObject(1) >> "A".bytes
        }
        def statement = Mock(Statement) { executeQuery(_) >> resultSet }
        def connection = Mock(JdbcConnection) { createStatement(_, _) >> statement }
        def database = Mock(InformixDatabase) {
            getConnection() >> connection
            isLiquibaseObject(_) >> false
            escapeTableName(_, _, "t") >> "t"
            isCaseSensitive() >> true
        }

        when:
        def changes = new MissingDataChangeGenerator().fixMissing(data, new DiffOutputControl(),
                database, database, null)

        then:
        changes.length == 1
        def column = ((InsertDataChange) changes[0]).columns[0]
        column.value == "A"
        column.valueComputed == null
    }

    def "informix binary containing NUL uses the unsupported marker"() {
        given:
        def table = new Table("cat", "schema", "t")
        def data = new Data().setTable(table)
        def metadata = Mock(ResultSetMetaData) {
            getColumnCount() >> 1
            getColumnName(1) >> "payload"
        }
        def resultSet = Mock(ResultSet) {
            getMetaData() >> metadata
            next() >>> [true, false]
            getObject(1) >> ([0x00] as byte[])
        }
        def statement = Mock(Statement) { executeQuery(_) >> resultSet }
        def connection = Mock(JdbcConnection) { createStatement(_, _) >> statement }
        def database = Mock(InformixDatabase) {
            getConnection() >> connection
            isLiquibaseObject(_) >> false
            escapeTableName(_, _, "t") >> "t"
            isCaseSensitive() >> true
        }

        when:
        def changes = new MissingDataChangeGenerator().fixMissing(data, new DiffOutputControl(),
                database, database, null)
        def column = ((InsertDataChange) changes[0]).columns[0]

        then:
        column.valueComputed != null
    }

    def "informix non-utf8 binary uses the unsupported marker"() {
        given:
        def table = new Table("cat", "schema", "t")
        def data = new Data().setTable(table)
        def metadata = Mock(ResultSetMetaData) {
            getColumnCount() >> 1
            getColumnName(1) >> "payload"
        }
        def resultSet = Mock(ResultSet) {
            getMetaData() >> metadata
            next() >>> [true, false]
            getObject(1) >> ([0xFF] as byte[])
        }
        def statement = Mock(Statement) { executeQuery(_) >> resultSet }
        def connection = Mock(JdbcConnection) { createStatement(_, _) >> statement }
        def database = Mock(InformixDatabase) {
            getConnection() >> connection
            isLiquibaseObject(_) >> false
            escapeTableName(_, _, "t") >> "t"
            isCaseSensitive() >> true
        }

        when:
        def changes = new MissingDataChangeGenerator().fixMissing(data, new DiffOutputControl(),
                database, database, null)
        def column = ((InsertDataChange) changes[0]).columns[0]

        then:
        column.valueComputed != null
    }
}
