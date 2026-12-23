package liquibase.parser.core.formattedsql

import liquibase.change.core.RawSQLChange
import liquibase.exception.ChangeLogParseException
import liquibase.precondition.core.SqlPrecondition
import liquibase.precondition.core.TableExistsPrecondition
import liquibase.precondition.core.ViewExistsPrecondition
import spock.lang.Specification
import spock.lang.Unroll

class FormattedParserCoverageTest extends Specification {

    private static Object invoke(String name, Class[] types, Object... args) {
        def method = FormattedSqlChangeLogParser.getDeclaredMethod(name, types)
        method.setAccessible(true)
        try {
            return method.invoke(new FormattedSqlChangeLogParser(), args)
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.cause
        }
    }

    def "view-exists precondition parses schema and name"() {
        when:
        def precondition = (ViewExistsPrecondition) invoke("parseViewExistsCondition", [String] as Class[], "view:my_view schema:my_schema")

        then:
        precondition.viewName == "my_view"
        precondition.schemaName == "my_schema"
    }

    def "view-exists precondition rejects a missing name"() {
        when:
        invoke("parseViewExistsCondition", [String] as Class[], "schema:my_schema")

        then:
        thrown(ChangeLogParseException)
    }

    def "table-exists precondition parses schema and name"() {
        when:
        def precondition = (TableExistsPrecondition) invoke("parseTableExistsCondition", [String] as Class[], "table:my_table schema:my_schema")

        then:
        precondition.tableName == "my_table"
        precondition.schemaName == "my_schema"
    }

    def "sql-check precondition parses expected result and sql"() {
        when:
        def precondition = (SqlPrecondition) invoke("parseSqlCheckCondition", [String] as Class[], 'expectedResult:"0" select count(*) from dual')

        then:
        precondition.expectedResult == "0"
        precondition.sql.contains("select count(*)")
    }

    def "sql-check precondition rejects an empty body"() {
        when:
        invoke("parseSqlCheckCondition", [String] as Class[], "")

        then:
        thrown(ChangeLogParseException)
    }

    def "isNotEndDelimiter ignores changes with an explicit delimiter"() {
        given:
        def change = new RawSQLChange()
        change.setSql("\n/")
        change.setEndDelimiter(";")

        expect:
        !invoke("isNotEndDelimiter", [liquibase.change.AbstractSQLChange] as Class[], change)
    }

    def "quoted attribute parsing preserves colon-delimited values"() {
        expect:
        invoke("parseStringAttribute", [String, String] as Class[], 'labels:"a:b"', "labels").contains("a:b")
        invoke("parseStringAttribute", [String, String] as Class[], "labels:a:b", "labels").contains("a:b")
        invoke("parseStringAttribute", [String, String] as Class[], "other:x", "labels") == null
    }
}
