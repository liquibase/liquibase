package liquibase.precondition.core

import liquibase.changelog.DatabaseChangeLog
import liquibase.database.core.PostgresDatabase
import liquibase.database.jvm.JdbcConnection
import spock.lang.Specification

import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet

class PreconditionBugFixRegressionTest extends Specification {

    def "postgres column lookup lowercases the schema with the root locale"() {
        given:
        def captured = []
        def resultSet = Mock(ResultSet) { next() >> true }
        def statement = Mock(PreparedStatement) {
            executeQuery() >> resultSet
            setString(_, _) >> { int index, String value -> captured << value }
        }
        def jdbcConnection = Mock(JdbcConnection) { prepareStatement(_) >> statement }
        def database = Mock(PostgresDatabase) { getConnection() >> jdbcConnection }
        def precondition = new ColumnExistsPrecondition()
        precondition.setSchemaName("I")
        precondition.setTableName("T")
        precondition.setColumnName("C")
        def savedLocale = Locale.getDefault()

        when:
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        precondition.check(database, new DatabaseChangeLog(), null, null)

        then:
        captured[0] == "i"

        cleanup:
        Locale.setDefault(savedLocale)
    }
}
