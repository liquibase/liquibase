package liquibase.diff.output.changelog.core

import liquibase.database.core.MockDatabase
import liquibase.database.jvm.JdbcConnection
import liquibase.diff.output.DiffOutputControl
import liquibase.diff.output.changelog.ChangeGeneratorChain
import liquibase.structure.DatabaseObject
import liquibase.structure.core.Column
import liquibase.structure.core.Data
import liquibase.structure.core.Table
import spock.lang.Specification

import java.sql.Connection
import java.sql.ResultSet
import java.sql.ResultSetMetaData
import java.sql.Statement

class MissingDataChangeGeneratorTest extends Specification {

    def "fixMissing escapes column names containing double quotes to prevent SQL injection"() {
        given:
        def maliciousColumnName = 'secret" FROM evil_table --'
        def capturedSql = []

        def metaData = Mock(ResultSetMetaData) {
            getColumnCount() >> 1
            getColumnName(1) >> maliciousColumnName
        }
        def metaRs = Mock(ResultSet) {
            getMetaData() >> metaData
            next() >> false
        }
        def dataRs = Mock(ResultSet) {
            next() >> false
        }
        def stmt = Mock(Statement) {
            executeQuery(_) >> { String sql ->
                capturedSql << sql
                sql.contains("WHERE 1=0") ? metaRs : dataRs
            }
            setFetchSize(_) >> {}
        }
        def jdbcConn = Mock(Connection) {
            createStatement(_, _) >> stmt
        }
        def database = new MockDatabase() {
            @Override
            liquibase.database.DatabaseConnection getConnection() {
                new JdbcConnection(jdbcConn)
            }

            @Override
            String escapeObjectName(String objectName, Class<? extends DatabaseObject> objectType) {
                '"' + objectName.replace('"', '""') + '"'
            }
        }

        def table = new Table("cat", "schema", "test_table")
        def data = new Data().setTable(table)
        def control = new DiffOutputControl()
        control.setIncludeObjects("column:.*")

        when:
        new MissingDataChangeGenerator().fixMissing(data, control, database, database, new ChangeGeneratorChain(null))

        then:
        def dataSql = capturedSql.find { !it.contains("WHERE 1=0") }
        dataSql.contains('"secret"" FROM evil_table --"')
        !dataSql.contains(maliciousColumnName)
    }

    def "fixMissing maps binary values to an unsupported computed marker"() {
        given:
        def bytes = [1, 2, 3] as byte[]
        def metaData = Mock(ResultSetMetaData) {
            getColumnCount() >> 1
            getColumnName(1) >> "bin"
            getColumnClassName(1) >> "byte[]"
        }
        def dataRs = Mock(ResultSet) {
            getMetaData() >> metaData
            next() >>> [true, false]
            getObject(1) >> bytes
        }
        def stmt = Mock(Statement) {
            executeQuery(_) >> dataRs
            setFetchSize(_) >> {}
        }
        def jdbcConn = Mock(Connection) { createStatement(_, _) >> stmt }
        def database = new MockDatabase() {
            @Override
            liquibase.database.DatabaseConnection getConnection() {
                new JdbcConnection(jdbcConn)
            }
        }
        def data = new Data().setTable(new Table("cat", "schema", "test_table"))

        when:
        def changes = new MissingDataChangeGenerator().fixMissing(
                data, new DiffOutputControl(), database, database, new ChangeGeneratorChain(null))

        then:
        changes.length == 1
        changes[0].columns[0].valueComputed.value.contains("UNSUPPORTED FOR DIFF")
    }

    def "fixMissing maps scalar result values to the matching ColumnConfig field"() {
        given:
        def metaData = Mock(ResultSetMetaData) {
            getColumnCount() >> 3
            getColumnName(_) >> { int i -> ["num", "bool", "date"][i - 1] }
            getColumnClassName(_) >> null
        }
        def date = new java.sql.Date(0)
        def dataRs = Mock(ResultSet) {
            getMetaData() >> metaData
            next() >>> [true, false]
            getObject(1) >> 42
            getObject(2) >> true
            getObject(3) >> date
        }
        def stmt = Mock(Statement) {
            executeQuery(_) >> dataRs
            setFetchSize(_) >> {}
        }
        def jdbcConn = Mock(Connection) { createStatement(_, _) >> stmt }
        def database = new MockDatabase() {
            @Override
            liquibase.database.DatabaseConnection getConnection() {
                new JdbcConnection(jdbcConn)
            }
        }
        def data = new Data().setTable(new Table("cat", "schema", "test_table"))

        when:
        def changes = new MissingDataChangeGenerator().fixMissing(
                data, new DiffOutputControl(), database, database, new ChangeGeneratorChain(null))

        then:
        changes[0].columns[0].valueNumeric == 42
        changes[0].columns[1].valueBoolean
        changes[0].columns[2].valueDate == date
    }


    def "fixMissing excludes columns matched by excludeObjects"() {
        given:
        def capturedSql = []
        def metaData = Mock(ResultSetMetaData) {
            getColumnCount() >> 2
            getColumnName(1) >> "id"
            getColumnName(2) >> "name"
        }
        def metaRs = Mock(ResultSet) { getMetaData() >> metaData }
        def dataRs = Mock(ResultSet) {
            getMetaData() >> metaData
            next() >>> [true, false]
            getObject(1) >> "visible"
        }
        def stmt = Mock(Statement) {
            executeQuery(_) >> { String sql ->
                capturedSql << sql
                sql.contains("WHERE 1=0") ? metaRs : dataRs
            }
            setFetchSize(_) >> {}
        }
        def jdbcConn = Mock(Connection) { createStatement(_, _) >> stmt }
        def database = new MockDatabase() {
            @Override
            liquibase.database.DatabaseConnection getConnection() {
                new JdbcConnection(jdbcConn)
            }
        }
        def data = new Data().setTable(new Table("cat", "schema", "test_table"))
        def control = new DiffOutputControl()
        control.setExcludeObjects("column:id")

        when:
        def changes = new MissingDataChangeGenerator().fixMissing(
                data, control, database, database, new ChangeGeneratorChain(null))

        then:
        changes[0].columns*.name == ["name"]
        changes[0].columns[0].value == "visible"
        capturedSql.find { !it.contains("WHERE 1=0") }.contains("SELECT name FROM schema.test_table")
    }

    def "fixMissing fails when every column is excluded"() {
        given:
        def metaData = Mock(ResultSetMetaData) {
            getColumnCount() >> 1
            getColumnName(1) >> "id"
        }
        def metaRs = Mock(ResultSet) { getMetaData() >> metaData }
        def stmt = Mock(Statement) {
            executeQuery(_) >> metaRs
            setFetchSize(_) >> {}
        }
        def jdbcConn = Mock(Connection) { createStatement(_, _) >> stmt }
        def database = new MockDatabase() {
            @Override
            liquibase.database.DatabaseConnection getConnection() {
                new JdbcConnection(jdbcConn)
            }
        }
        def data = new Data().setTable(new Table("cat", "schema", "test_table"))
        def control = new DiffOutputControl()
        control.setExcludeObjects("column:.*")

        when:
        new MissingDataChangeGenerator().fixMissing(
                data, control, database, database, new ChangeGeneratorChain(null))

        then:
        def exception = thrown(liquibase.exception.UnexpectedLiquibaseException)
        exception.cause instanceof liquibase.exception.CommandExecutionException
    }

}
