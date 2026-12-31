package liquibase.precondition.core

import liquibase.Contexts
import liquibase.Liquibase
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.PreconditionFailedException
import liquibase.precondition.PreconditionFactory
import liquibase.sdk.resource.MockResourceAccessor
import spock.lang.Specification
import spock.lang.Unroll

import java.sql.DriverManager

class ColumnIsNullablePreconditionTest extends Specification {

    Database database

    def setup() {
        def connection = DriverManager.getConnection("jdbc:h2:mem:nullable${System.nanoTime()};DB_CLOSE_DELAY=-1", "sa", "")
        database = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(new JdbcConnection(connection))
        execute("CREATE SCHEMA other")
        execute("CREATE TABLE person (id INT PRIMARY KEY, name VARCHAR(36) NOT NULL, nickname VARCHAR(36))")
        execute("CREATE TABLE other.person (id INT PRIMARY KEY, name VARCHAR(36))")
    }

    def cleanup() {
        database?.close()
    }

    def "is registered"() {
        expect:
        PreconditionFactory.getInstance().create("columnIsNullable") instanceof ColumnIsNullablePrecondition
    }

    @Unroll
    def "passes for nullable column #schemaName #tableName.#columnName"() {
        when:
        precondition(schemaName, tableName, columnName).check(database, null, null, null)

        then:
        noExceptionThrown()

        where:
        schemaName | tableName | columnName
        null       | "person"  | "nickname"
        null       | "PERSON"  | "NICKNAME"
        "OTHER"    | "person"  | "name"
    }

    @Unroll
    def "fails for #tableName.#columnName with '#message'"() {
        when:
        precondition(null, tableName, columnName).check(database, null, null, null)

        then:
        def e = thrown(PreconditionFailedException)
        e.failedPreconditions[0].message == "Column '$tableName.$columnName' $message"

        where:
        tableName | columnName | message
        "person"  | "name"     | "is not nullable"
        "person"  | "id"       | "is not nullable"
        "person"  | "missing"  | "does not exist"
        "missing" | "name"     | "does not exist"
    }

    @Unroll
    def "finds an H2 column when the default catalog is the schema name and catalogName is #catalogName"() {
        given:
        database.setDefaultCatalogName("other")
        def precondition = precondition("other", "person", "name")
        precondition.catalogName = catalogName

        when:
        precondition.check(database, null, null, null)

        then:
        noExceptionThrown()

        where:
        catalogName << [null, "other"]
    }

    def "finds a computed H2 column"() {
        given:
        execute("CREATE TABLE computed (price INT, total INT GENERATED ALWAYS AS (price * 2))")

        when:
        precondition(null, "computed", "total").check(database, null, null, null)

        then:
        noExceptionThrown()
    }

    @Unroll
    def "tableName and columnName are required"() {
        expect:
        precondition(null, tableName, columnName).validate(database).hasErrors() == hasErrors

        where:
        tableName | columnName | hasErrors
        "person"  | "name"     | false
        null      | "name"     | true
        "person"  | null       | true
    }

    def "can be used in an XML changelog"() {
        given:
        def changeSet = { String id, String column ->
            """<changeSet id="$id" author="test">
                 <preConditions onFail="MARK_RAN"><not><columnIsNullable tableName="person" columnName="$column"/></not></preConditions>
                 <dropNotNullConstraint tableName="person" columnName="$column" columnDataType="VARCHAR(36)"/>
               </changeSet>"""
        }
        def changelog = """<?xml version="1.0" encoding="UTF-8"?>
            <databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
                xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog http://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd">
              ${changeSet("not-null", "name")}
              ${changeSet("nullable", "nickname")}
            </databaseChangeLog>"""
        def liquibase = new Liquibase("changelog.xml", new MockResourceAccessor(["changelog.xml": changelog.toString()]), database)

        when:
        liquibase.update(new Contexts())

        then:
        database.getRanChangeSetList().collectEntries { [it.id, it.execType.name()] } == ["not-null": "EXECUTED", "nullable": "MARK_RAN"]
        precondition(null, "person", "name").check(database, null, null, null)
    }

    private static ColumnIsNullablePrecondition precondition(String schemaName, String tableName, String columnName) {
        return new ColumnIsNullablePrecondition(schemaName: schemaName, tableName: tableName, columnName: columnName)
    }

    private void execute(String sql) {
        ((JdbcConnection) database.connection).createStatement().withCloseable { it.execute(sql) }
    }
}
