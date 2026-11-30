package liquibase.command.update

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
import spock.lang.Shared
import spock.lang.Specification

import java.sql.DriverManager

@LiquibaseIntegrationTest
class SqlPreconditionPostgresIntegrationTest extends Specification {

    @Shared
    private DatabaseTestSystem postgres = (DatabaseTestSystem) Scope.currentScope
            .getSingleton(TestSystemFactory).getTestSystem("postgresql")

    def "sqlCheck uses the API default schema with globalCheck=#globalCheck and runInTransaction=#runInTransaction"() {
        given:
        def connection = DriverManager.getConnection(postgres.connectionUrl, postgres.username, postgres.password)
        connection.createStatement().withCloseable { statement ->
            statement.execute("CREATE SCHEMA precheck_8102")
            statement.execute("CREATE TABLE precheck_8102.precheck_data (id INT)")
            statement.execute("INSERT INTO precheck_8102.precheck_data VALUES (1)")
        }
        def database = new PostgresDatabase()
        database.connection = new JdbcConnection(connection)
        database.defaultSchemaName = "precheck_8102"
        def globalPreconditions = globalCheck ? '''
            <preConditions>
                <sqlCheck expectedResult="1">SELECT COUNT(*) FROM precheck_data</sqlCheck>
            </preConditions>
        ''' : ""
        def changelog = """
            <databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
                xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog https://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd">
                ${globalPreconditions}
                <changeSet id="1" author="test" runInTransaction="${runInTransaction}">
                    <preConditions>
                        <sqlCheck expectedResult="1">SELECT COUNT(*) FROM precheck_data</sqlCheck>
                    </preConditions>
                    <sql>INSERT INTO precheck_data VALUES (2)</sql>
                </changeSet>
                <changeSet id="2" author="test" runInTransaction="${runInTransaction}">
                    <preConditions>
                        <sqlCheck expectedResult="2">SELECT COUNT(*) FROM precheck_data</sqlCheck>
                    </preConditions>
                    <sql>INSERT INTO precheck_data VALUES (3)</sql>
                </changeSet>
            </databaseChangeLog>
        """
        def resourceAccessor = new MockResourceAccessor(["precheck.xml": changelog.toString()])

        when:
        new Liquibase("precheck.xml", resourceAccessor, database).update(new Contexts(), new LabelExpression())

        then:
        connection.createStatement().withCloseable { statement ->
            statement.executeQuery("SELECT COUNT(*) FROM precheck_8102.precheck_data").withCloseable { result ->
                assert result.next()
                result.getInt(1)
            }
        } == 3

        cleanup:
        if (connection != null) {
            if (!connection.autoCommit) {
                connection.rollback()
            }
            connection.autoCommit = true
            connection.createStatement().withCloseable { it.execute("DROP SCHEMA IF EXISTS precheck_8102 CASCADE") }
            connection.close()
        }
        resourceAccessor?.close()

        where:
        globalCheck | runInTransaction
        false       | true
        false       | false
        true        | true
        true        | false
    }
}