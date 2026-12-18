package liquibase.command.core

import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Liquibase
import liquibase.Scope
import liquibase.database.core.PostgresDatabase
import liquibase.database.jvm.JdbcConnection
import liquibase.extension.testing.testsystem.DatabaseTestSystem
import liquibase.extension.testing.testsystem.TestSystemFactory
import liquibase.extension.testing.testsystem.spock.LiquibaseIntegrationTest
import liquibase.sdk.resource.MockResourceAccessor
import liquibase.structure.core.Schema
import spock.lang.Shared
import spock.lang.Specification

import java.sql.DriverManager

@LiquibaseIntegrationTest
class SqlRollbackPostgresIntegrationTest extends Specification {

    @Shared
    private DatabaseTestSystem postgres = (DatabaseTestSystem) Scope.currentScope
            .getSingleton(TestSystemFactory).getTestSystem("postgresql")

    def "rollback-count uses the default schema for consecutive #format changesets with runInTransaction=#runInTransaction"() {
        given:
        def connection = DriverManager.getConnection(postgres.connectionUrl, postgres.username, postgres.password)
        def database = new PostgresDatabase()
        def schemaName = "rollback_8102"
        def quotedSchema = database.quoteObject(schemaName, Schema)
        connection.createStatement().withCloseable { statement ->
            statement.execute("SET SEARCH_PATH TO public")
            statement.execute("CREATE SCHEMA ${quotedSchema}")
        }
        database.connection = new JdbcConnection(connection)
        database.defaultSchemaName = schemaName
        def changelog = format == "sql" ? """--liquibase formatted sql
--changeset test:s1 runInTransaction:${runInTransaction}
CREATE TABLE sql_tbl (id INT PRIMARY KEY, v VARCHAR(20));
--rollback DROP TABLE sql_tbl;
--changeset test:s2 runInTransaction:${runInTransaction}
INSERT INTO sql_tbl (id, v) VALUES (1, 'a');
--rollback DELETE FROM sql_tbl;
""" : """
<databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
    xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog https://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd">
    <changeSet id="s1" author="test" runInTransaction="${runInTransaction}">
        <sql>CREATE TABLE sql_tbl (id INT PRIMARY KEY, v VARCHAR(20))</sql>
        <rollback><sql>DROP TABLE sql_tbl</sql></rollback>
    </changeSet>
    <changeSet id="s2" author="test" runInTransaction="${runInTransaction}">
        <sql>INSERT INTO sql_tbl (id, v) VALUES (1, 'a')</sql>
        <rollback><sql>DELETE FROM sql_tbl</sql></rollback>
    </changeSet>
</databaseChangeLog>
"""
        String path = "rollback.${format}"
        def resourceAccessor = new MockResourceAccessor([(path): changelog.toString()])
        def liquibase = new Liquibase(path, resourceAccessor, database)
        liquibase.update(new Contexts(), new LabelExpression())

        when:
        liquibase.rollback(2, new Contexts(), new LabelExpression())

        then:
        connection.createStatement().withCloseable { statement ->
            statement.executeQuery("SELECT to_regclass('${schemaName}.sql_tbl')").withCloseable { result ->
                assert result.next()
                assert result.getString(1) == null
            }
            statement.executeQuery("SELECT COUNT(*) FROM ${quotedSchema}.databasechangelog").withCloseable { result ->
                assert result.next()
                assert result.getInt(1) == 0
            }
            true
        }

        cleanup:
        if (connection != null) {
            if (!connection.autoCommit) {
                connection.rollback()
            }
            connection.autoCommit = true
            connection.createStatement().withCloseable { it.execute("DROP SCHEMA IF EXISTS ${quotedSchema} CASCADE") }
            connection.close()
        }
        resourceAccessor?.close()

        where:
        [format, runInTransaction] << [["sql", "xml"], [false, true]].combinations()
    }
}