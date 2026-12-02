package liquibase.diff.output.changelog.core

import liquibase.change.core.InsertDataChange
import liquibase.database.core.H2Database
import liquibase.database.core.InformixDatabase
import liquibase.database.jvm.JdbcConnection
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Data
import liquibase.structure.core.Table
import spock.lang.Specification

import java.sql.ResultSet
import java.sql.ResultSetMetaData
import java.sql.Statement

class MissingDataBinaryCoverageTest extends Specification {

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
}
