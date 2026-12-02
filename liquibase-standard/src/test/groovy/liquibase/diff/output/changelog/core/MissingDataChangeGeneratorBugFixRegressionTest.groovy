package liquibase.diff.output.changelog.core

import spock.lang.Specification

import java.sql.ResultSet
import java.sql.ResultSetMetaData

class MissingDataChangeGeneratorBugFixRegressionTest extends Specification {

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
}
