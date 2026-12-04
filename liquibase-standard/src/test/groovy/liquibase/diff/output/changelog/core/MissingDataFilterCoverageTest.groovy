package liquibase.diff.output.changelog.core

import spock.lang.Specification
import spock.lang.Unroll

import java.sql.ResultSet
import java.sql.ResultSetMetaData

class MissingDataFilterCoverageTest extends Specification {

    private ResultSet resultSet() {
        def metadata = Mock(ResultSetMetaData) {
            getColumnCount() >> 3
            getColumnName(1) >> "id"
            getColumnName(2) >> "name"
            getColumnName(3) >> "other"
        }
        return Mock(ResultSet) { getMetaData() >> metadata }
    }

    private static Object invoke(String name, Class[] types, Object... args) {
        def method = MissingDataChangeGenerator.getDeclaredMethod(name, types)
        method.setAccessible(true)
        return method.invoke(new MissingDataChangeGenerator(), args)
    }

    def "no filters returns every column"() {
        expect:
        invoke("identifyColumnNames", [ResultSet, String, String, boolean] as Class[],
                resultSet(), null, null, true) == ["id", "name", "other"]
    }

    @Unroll
    def "include filter '#filter' returns matching columns"() {
        expect:
        invoke("identifyColumnNames", [ResultSet, String, String, boolean] as Class[],
                resultSet(), null, filter, true) == expected

        where:
        filter           | expected
        "column:id"      | ["id"]
        "column:id|name" | ["id", "name"]
    }

    def "exclude filter returns the remaining columns"() {
        expect:
        invoke("identifyColumnNames", [ResultSet, String, String, boolean] as Class[],
                resultSet(), "column:id", null, true) == ["name", "other"]
    }

    def "extractColumnInfo handles column selectors"() {
        expect:
        invoke("extractColumnInfo", [String] as Class[], "column:id,name") == "id"
        invoke("extractColumnInfo", [String] as Class[], "other") == "other"
    }
}
