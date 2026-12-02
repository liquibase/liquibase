package liquibase.sqlgenerator.core

import liquibase.database.core.FirebirdDatabase
import liquibase.database.core.H2Database
import liquibase.database.core.SybaseASADatabase
import liquibase.statement.core.CreateViewStatement
import spock.lang.Specification

class CreateViewCoverageTest extends Specification {

    def "validation requires view name and select query"() {
        when:
        def errors = new CreateViewGenerator().validate(new CreateViewStatement(null, null, null, null, false),
                new H2Database(), null)

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.contains("viewName") }
        errors.errorMessages.any { it.contains("selectQuery") }
    }

    def "basic view generation prepends create view"() {
        when:
        def sql = new CreateViewGenerator().generateSql(
                new CreateViewStatement(null, null, "v", "select 1", false), new H2Database(), null)[0].sql

        then:
        sql.contains("CREATE VIEW")
        sql.contains("AS select 1")
    }

    def "sybase enables force view creation"() {
        when:
        def sql = new CreateViewGenerator().generateSql(
                new CreateViewStatement(null, null, "v", "select 1", false), new SybaseASADatabase(), null)

        then:
        sql[0].sql.contains("force_view_creation='ON'")
        sql[1].sql.contains("CREATE VIEW")
    }

    def "firebird replace uses recreate"() {
        when:
        def sql = new CreateViewGenerator().generateSql(
                new CreateViewStatement(null, null, "v", "select 1", true), new FirebirdDatabase(), null)[0].sql

        then:
        sql.contains("RECREATE")
    }
}
