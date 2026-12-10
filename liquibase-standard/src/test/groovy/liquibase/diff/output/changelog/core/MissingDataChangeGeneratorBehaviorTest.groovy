package liquibase.diff.output.changelog.core

import java.sql.Connection
import java.sql.ResultSet
import java.sql.ResultSetMetaData
import java.sql.Statement
import liquibase.change.core.InsertDataChange
import liquibase.database.core.H2Database
import liquibase.database.core.InformixDatabase
import liquibase.database.core.MockDatabase
import liquibase.database.jvm.JdbcConnection
import liquibase.diff.output.DiffOutputControl
import liquibase.diff.output.changelog.ChangeGeneratorChain
import liquibase.structure.DatabaseObject
import liquibase.structure.core.Column
import liquibase.structure.core.Data
import liquibase.structure.core.Table
import spock.lang.Specification

class MissingDataChangeGeneratorBehaviorTest extends Specification {

    // ---- merged from MissingDataChangeGeneratorBugFixRegressionTest.groovy ----


    def "column filtering rejects both include and exclude filters"() {
        given:
        def metadata = Mock(ResultSetMetaData) {
            getColumnCount() >> 2
            getColumnName(1) >> "id"
            getColumnName(2) >> "name"
        }
        def resultSet = Mock(ResultSet) { getMetaData() >> metadata }
        def method = MissingDataChangeGenerator.getDeclaredMethod("identifyColumnNames",
                ResultSet, String, String, boolean)
        method.setAccessible(true)

        when:
        try {
            method.invoke(new MissingDataChangeGenerator(), resultSet, "column:id", "column:id", true)
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.cause
        }

        then:
        def error = thrown(IllegalArgumentException)
        error.message.contains("excludeObjects")
    }

    // ---- merged from MissingDataInformixBinaryBugFixRegressionTest.groovy ----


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

        when: "the generator decodes with the configured output encoding (pinned to UTF-8 here)"
        def changes = liquibase.Scope.child(
                [(liquibase.GlobalConfiguration.OUTPUT_FILE_ENCODING.key): "UTF-8"], {
            return new MissingDataChangeGenerator().fixMissing(data, new DiffOutputControl(),
                    database, database, null)
        } as liquibase.Scope.ScopedRunnerWithReturn<Object[]>)
        def column = ((InsertDataChange) changes[0]).columns[0]

        then:
        column.valueComputed != null
    }

    // ---- merged from MissingDataBinaryCoverageTest.groovy ----


    private InsertDataChange generate(Object cellValue, def database) {
        def table = new Table("cat", "schema", "t")
        def metadata = Mock(ResultSetMetaData) {
            getColumnCount() >> 1
            getColumnName(1) >> "payload"
        }
        def resultSet = Mock(ResultSet) {
            getMetaData() >> metadata
            next() >>> [true, false]
            getObject(1) >> cellValue
        }
        def statement = Mock(Statement) { executeQuery(_) >> resultSet }
        def connection = Mock(JdbcConnection) { createStatement(_, _) >> statement }
        database.getConnection() >> connection
        database.isLiquibaseObject(_) >> false
        database.escapeTableName(_, _, "t") >> "t"
        database.isCaseSensitive() >> true

        def changes = new MissingDataChangeGenerator().fixMissing(new Data().setTable(table),
                new DiffOutputControl(), database, database, null)
        return (InsertDataChange) changes[0]
    }

    def "non-informix binary values use the unsupported placeholder"() {
        given:
        def database = Mock(H2Database)

        when:
        def column = generate("A".bytes, database).columns[0]

        then:
        column.valueComputed != null
    }

    def "null cells become null values"() {
        given:
        def database = Mock(H2Database)

        when:
        def column = generate(null, database).columns[0]

        then:
        column.value == null
    }

    def "informix binary remains a literal"() {
        given:
        def database = Mock(InformixDatabase)

        when:
        def column = generate("A".bytes, database).columns[0]

        then:
        column.value == "A"
        column.valueComputed == null
    }

    // ---- merged from MissingDataChangeGeneratorTest.groovy ----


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
