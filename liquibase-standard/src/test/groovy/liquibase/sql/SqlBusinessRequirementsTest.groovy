package liquibase.sql

import liquibase.structure.core.Table
import spock.lang.Specification

class SqlBusinessRequirementsTest extends Specification {

    def "unparsed sql keeps sql, delimiter and affected objects"() {
        given:
        def table = new Table(null, "PUBLIC", "ACCOUNT")
        def sql = new UnparsedSql("SELECT * FROM ACCOUNT", table)

        expect:
        sql.toSql() == "SELECT * FROM ACCOUNT"
        sql.endDelimiter == ";"
        sql.affectedDatabaseObjects.contains(table)
        sql.toString().contains("SELECT * FROM ACCOUNT")
    }

    def "unparsed sql accepts a custom end delimiter"() {
        given:
        def sql = new UnparsedSql("SELECT 1", "GO")

        expect:
        sql.endDelimiter == "GO"
        sql.affectedDatabaseObjects != null
    }

    def "single line comment renders comment text and terminator"() {
        given:
        def comment = new SingleLineComment("a comment", "--")

        expect:
        comment.toSql() == "-- a comment"
        comment.toString().contains("-- a comment")
        comment.endDelimiter == "\n"
        comment.affectedDatabaseObjects != null
    }

    def "callable sql exposes sql, delimiter and expected status"() {
        given:
        def sql = new CallableSql("{call procedure()}", ";", "SUCCESS")

        expect:
        sql.toSql() == "{call procedure()}"
        sql.endDelimiter == ";"
        sql.expectedStatus == "SUCCESS"
        sql.affectedDatabaseObjects != null
    }

    def "callable sql supports a default delimiter"() {
        given:
        def sql = new CallableSql("{call procedure()}", "SUCCESS")

        expect:
        sql.toSql() == "{call procedure()}"
        sql.endDelimiter == ";"
        sql.expectedStatus == "SUCCESS"
    }
}
