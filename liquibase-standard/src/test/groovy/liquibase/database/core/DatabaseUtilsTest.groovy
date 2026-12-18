package liquibase.database.core

import liquibase.Contexts
import liquibase.GlobalConfiguration
import liquibase.LabelExpression
import liquibase.Liquibase
import liquibase.Scope
import liquibase.command.CommandScope
import liquibase.command.core.helpers.DbUrlConnectionCommandStep
import liquibase.database.OfflineConnection
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.DatabaseException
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
        schema << ['SOME_SCHEMA', 'SCHEMA WITH SPACES', 'SCHEMA"WITH"QUOTES', "SCHEMA'WITH'APOSTROPHES"]
    }

    @Unroll
    def "H2 initialization matches schema #schema exactly with preserveSchemaCase=#preserveSchemaCase"() {
        given:
        def connection = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", "")
        connection.createStatement().withCloseable {
            it.execute('CREATE SCHEMA "MixedCase"')
        }
        def database = new H2Database()
        database.connection = new JdbcConnection(connection)

        when:
        Scope.child([(GlobalConfiguration.PRESERVE_SCHEMA_CASE.key): preserveSchemaCase], {
            DatabaseUtils.initializeDatabase(null, schema, database)
        } as Scope.ScopedRunner)

        then:
        connection.schema == expectedSchema

        cleanup:
        database?.close()

        where:
        schema      | preserveSchemaCase | expectedSchema
        'MixedCase' | true               | 'MixedCase'
        'MIXEDCASE' | true               | 'PUBLIC'
        'mixedcase' | true               | 'PUBLIC'
        'MixedCase' | false              | 'PUBLIC'
        'MISSING'   | false              | 'PUBLIC'
    }

    @Unroll
    def "H2 changelog can create the default schema using #connectionPath connection initialization"() {
        given:
        def url = "jdbc:h2:mem:" + UUID.randomUUID()
        def connection = DriverManager.getConnection(url, "sa", "")
        def resources = new MockResourceAccessor([
                "bootstrap.sql": """--liquibase formatted sql
--changeset test:1
CREATE SCHEMA APP;
CREATE TABLE APP.example (id INT);
"""
        ])
        def database
        def liquibase

        when:
        if (connectionPath == 'command line') {
            database = CommandLineUtils.createDatabaseObject(resources, url, "sa", "", "org.h2.Driver",
                    null, 'APP', false, false, null, null, null, null, 'PUBLIC', null, null)
        } else {
            Scope.child([(GlobalConfiguration.LIQUIBASE_SCHEMA_NAME.key): 'PUBLIC'], {
                database = new DbUrlConnectionCommandStep().obtainDatabase(new CommandScope('update')
                        .addArgumentValue('url', url)
                        .addArgumentValue('username', 'sa')
                        .addArgumentValue('password', '')
                        .addArgumentValue('defaultSchemaName', 'APP'))
            } as Scope.ScopedRunner)
        }
        liquibase = new Liquibase('bootstrap.sql', resources, database)
        liquibase.update(new Contexts(), new LabelExpression())

        then:
        connection.createStatement().withCloseable { statement ->
            statement.executeQuery('SELECT COUNT(*) FROM APP.example').withCloseable {
                assert it.next()
                assert it.getInt(1) == 0
            }
            statement.executeQuery('SELECT COUNT(*) FROM PUBLIC.DATABASECHANGELOG').withCloseable {
                assert it.next()
                assert it.getInt(1) == 1
            }
            statement.executeQuery('SELECT LOCKED FROM PUBLIC.DATABASECHANGELOGLOCK').withCloseable {
                assert it.next()
                assert !it.getBoolean(1)
            }
            true
        }

        cleanup:
        database?.close()
        connection?.close()
        resources?.close()

        where:
        connectionPath << ['command line', 'command step']
    }

    @Unroll
    def "H2 initialization resolves #schema with #settings and preserveSchemaCase=#preserveSchemaCase"() {
        given:
        def connection = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID() + settings, "sa", "")
        connection.createStatement().withCloseable {
            it.execute('CREATE SCHEMA app')
            it.execute('CREATE SCHEMA "MixedCase"')
        }
        def initialSchema = connection.schema
        def database = new H2Database()
        database.connection = new JdbcConnection(connection)

        when:
        Scope.child([(GlobalConfiguration.PRESERVE_SCHEMA_CASE.key): preserveSchemaCase], {
            DatabaseUtils.initializeDatabase(null, schema, database)
        } as Scope.ScopedRunner)

        then:
        connection.schema == (expectedSchema ?: initialSchema)

        cleanup:
        database?.close()

        where:
        settings                   | schema      | preserveSchemaCase | expectedSchema
        ''                         | 'app'       | false              | 'APP'
        ';DATABASE_TO_LOWER=TRUE'   | 'app'       | false              | 'app'
        ';DATABASE_TO_LOWER=TRUE'   | 'APP'       | false              | 'app'
        ';DATABASE_TO_LOWER=TRUE'   | 'App'       | false              | 'app'
        ';DATABASE_TO_UPPER=FALSE'  | 'app'       | false              | 'app'
        ';DATABASE_TO_UPPER=FALSE'  | 'APP'       | false              | null
        ';DATABASE_TO_UPPER=FALSE'  | 'App'       | false              | null
        ';DATABASE_TO_LOWER=TRUE'   | 'app'       | true               | 'app'
        ';DATABASE_TO_LOWER=TRUE'   | 'APP'       | true               | null
        ';DATABASE_TO_UPPER=FALSE'  | 'app'       | true               | 'app'
        ';DATABASE_TO_UPPER=FALSE'  | 'APP'       | true               | null
        ';DATABASE_TO_LOWER=TRUE'   | 'MixedCase' | true               | 'MixedCase'
        ';DATABASE_TO_LOWER=TRUE'   | 'mixedcase' | true               | null
        ';DATABASE_TO_UPPER=FALSE'  | 'MixedCase' | true               | 'MixedCase'
        ';DATABASE_TO_UPPER=FALSE'  | 'mixedcase' | true               | null
        ';DATABASE_TO_LOWER=TRUE'   | 'MISSING'   | false              | null
        ';DATABASE_TO_UPPER=FALSE'  | 'MISSING'   | false              | null
    }

    def "H2 initialization propagates errors other than a missing schema"() {
        given:
        def connection = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", "")
        def database = new H2Database()
        database.connection = new JdbcConnection(connection)
        connection.close()

        when:
        DatabaseUtils.initializeDatabase(null, 'APP', database)

        then:
        thrown(DatabaseException)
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
