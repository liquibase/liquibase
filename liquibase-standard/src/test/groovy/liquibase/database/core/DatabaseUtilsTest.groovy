package liquibase.database.core

import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Liquibase
import liquibase.database.OfflineConnection
import liquibase.database.jvm.JdbcConnection
import liquibase.integration.commandline.CommandLineUtils
import liquibase.sdk.resource.MockResourceAccessor
import liquibase.test.JUnitResourceAccessor
import spock.lang.Specification
import spock.lang.Unroll

import java.sql.DriverManager

class DatabaseUtilsTest extends Specification {

    @Unroll
    def "H2 changelogSync uses configured default schema #defaultSchema and tracking schema #trackingSchema"() {
        given:
        def url = "jdbc:h2:mem:" + UUID.randomUUID()
        def connection = DriverManager.getConnection(url, "sa", "")
        connection.createStatement().withCloseable {
            it.execute('CREATE SCHEMA SOME_SCHEMA')
            it.execute('CREATE SCHEMA TRACKING')
        }
        def resources = new MockResourceAccessor([
                "baseline.sql": "--liquibase formatted sql\n--changeset test:1\nCREATE TABLE example (id INT);"
        ])
        // Match Maven's database creation path and its default output-qualification flags.
        def database = CommandLineUtils.createDatabaseObject(resources, url, "sa", "", "org.h2.Driver",
                null, defaultSchema, false, false, null, null, null, null, trackingSchema, null, null)
        def liquibase = new Liquibase("baseline.sql", resources, database)
        def expectedSchema = trackingSchema ?: defaultSchema ?: 'PUBLIC'

        when:
        liquibase.changeLogSync(new Contexts(), new LabelExpression())
        liquibase.changeLogSync(new Contexts(), new LabelExpression())

        then:
        connection.createStatement().withCloseable { statement ->
            statement.executeQuery("SELECT TABLE_SCHEMA, TABLE_NAME FROM INFORMATION_SCHEMA.TABLES " +
                    "WHERE TABLE_NAME IN ('DATABASECHANGELOG', 'DATABASECHANGELOGLOCK')").withCloseable { rows ->
                def tables = []
                while (rows.next()) {
                    tables << [rows.getString(1), rows.getString(2)]
                }
                assert tables.toSet() == [[expectedSchema, 'DATABASECHANGELOG'],
                                          [expectedSchema, 'DATABASECHANGELOGLOCK']].toSet()
            }
            statement.executeQuery("SELECT COUNT(*) FROM ${expectedSchema}.DATABASECHANGELOG").withCloseable {
                assert it.next()
                assert it.getInt(1) == 1
            }
            true
        }

        cleanup:
        liquibase?.close()
        connection?.close()
        resources?.close()

        where:
        defaultSchema | trackingSchema
        'SOME_SCHEMA' | 'SOME_SCHEMA'
        'SOME_SCHEMA' | 'TRACKING'
        'SOME_SCHEMA' | null
        null          | 'TRACKING'
        null          | null
    }

    @Unroll
    def "H2 initialization sets connection schema to #schema"() {
        given:
        def connection = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", "")
        connection.createStatement().withCloseable {
            it.execute('CREATE SCHEMA "' + schema.replace('"', '""') + '"')
        }
        def database = new H2Database()
        database.connection = new JdbcConnection(connection)

        when:
        DatabaseUtils.initializeDatabase(null, schema, database)

        then:
        connection.schema == schema

        cleanup:
        database?.close()

        where:
        schema << ['SOME_SCHEMA', 'SCHEMA WITH SPACES', 'SCHEMA"WITH"QUOTES']
    }

    def "H2 initialization without a default schema preserves the connection schema"() {
        given:
        def connection = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", "")
        def database = new H2Database()
        database.connection = new JdbcConnection(connection)

        when:
        DatabaseUtils.initializeDatabase('IGNORED_CATALOG', null, database)

        then:
        connection.schema == 'PUBLIC'

        cleanup:
        database?.close()
    }

    def "H2 initialization does not execute SQL for an offline connection"() {
        given:
        def resources = new JUnitResourceAccessor()
        def database = new H2Database()
        database.connection = new OfflineConnection('offline:h2', resources)

        when:
        DatabaseUtils.initializeDatabase(null, 'SOME_SCHEMA', database)

        then:
        noExceptionThrown()

        cleanup:
        database?.close()
        resources?.close()
    }
}
