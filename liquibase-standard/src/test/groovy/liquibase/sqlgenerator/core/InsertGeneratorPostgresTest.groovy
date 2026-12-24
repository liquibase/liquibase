package liquibase.sqlgenerator.core

import liquibase.change.ColumnConfig
import liquibase.database.Database
import liquibase.database.core.CockroachDatabase
import liquibase.database.core.H2Database
import liquibase.database.core.PostgresDatabase
import liquibase.exception.DatabaseException
import liquibase.sqlgenerator.SqlGeneratorFactory
import liquibase.statement.InsertExecutablePreparedStatement
import liquibase.statement.core.InitializeDatabaseChangeLogLockTableStatement
import liquibase.statement.core.InsertOrUpdateStatement
import liquibase.statement.core.InsertSetStatement
import liquibase.statement.core.InsertStatement
import spock.lang.Specification
import spock.lang.Unroll

class InsertGeneratorPostgresTest extends Specification {

    private static PostgresDatabase postgres(Integer majorVersion) {
        return new PostgresDatabase() {
            @Override
            int getDatabaseMajorVersion() throws DatabaseException {
                if (majorVersion == null) {
                    throw new DatabaseException("version not available")
                }
                return majorVersion
            }
        }
    }

    private static CockroachDatabase cockroach(int majorVersion, int minorVersion) {
        return new CockroachDatabase() {
            @Override
            int getDatabaseMajorVersion() throws DatabaseException {
                return majorVersion
            }

            @Override
            int getDatabaseMinorVersion() throws DatabaseException {
                return minorVersion
            }
        }
    }

    private static InsertStatement insert(int id) {
        return new InsertStatement(null, null, "person").addColumnValue("id", id)
    }

    @Unroll
    def "insert on PostgreSQL #version uses OVERRIDING SYSTEM VALUE only when it is supported"() {
        expect:
        new InsertGenerator().generateSql(insert(1), postgres(version), null)[0].toSql() == expected

        where:
        version | expected
        9       | "INSERT INTO person (id) VALUES (1)"
        10      | "INSERT INTO person (id) OVERRIDING SYSTEM VALUE VALUES (1)"
        18      | "INSERT INTO person (id) OVERRIDING SYSTEM VALUE VALUES (1)"
        null    | "INSERT INTO person (id) VALUES (1)"
    }

    @Unroll
    def "insert on CockroachDB #major / #minor uses OVERRIDING SYSTEM VALUE only when it is supported"() {
        expect:
        new InsertGenerator().generateSql(insert(1), cockroach(major, minor), null)[0].toSql() == expected

        where:
        major | minor | expected
        21    | 2     | "INSERT INTO person (id) VALUES (1)"
        25    | 4     | "INSERT INTO person (id) VALUES (1)"
        26    | 2     | "INSERT INTO person (id) VALUES (1)"
        26    | 3     | "INSERT INTO person (id) OVERRIDING SYSTEM VALUE VALUES (1)"
        27    | 1     | "INSERT INTO person (id) OVERRIDING SYSTEM VALUE VALUES (1)"
    }

    @Unroll
    def "insert on #database.shortName without a known version has no clause"() {
        expect:
        new InsertGenerator().generateSql(insert(1), database, null)[0].toSql() == "INSERT INTO person (id) VALUES (1)"

        where:
        database << [new CockroachDatabase(), new H2Database()]
    }

    @Unroll
    def "insert into the #description table has no clause"() {
        given:
        def database = postgres(17)
        customize(database)
        def statement = new InsertStatement(database.getLiquibaseCatalogName(), database.getLiquibaseSchemaName(), tableName(database))
                .addColumnValue("id", 1)

        when:
        def sql = new InsertGenerator().generateSql(statement, database, null)[0].toSql()

        then:
        sql.endsWith("(id) VALUES (1)")

        where:
        description                     | customize                                                | tableName
        "change log"                    | { }                                                      | { it.getDatabaseChangeLogTableName() }
        "change log lock"               | { }                                                      | { it.getDatabaseChangeLogLockTableName() }
        "renamed change log"            | { it.setDatabaseChangeLogTableName("my_log") }           | { "my_log" }
        "renamed change log lock"       | { it.setDatabaseChangeLogLockTableName("my_lock") }      | { "my_lock" }
        "change log in its own schema"  | { it.setLiquibaseSchemaName("lb") }                      | { it.getDatabaseChangeLogTableName() }
    }

    def "lock table initialization has no clause"() {
        when:
        def sql = SqlGeneratorFactory.getInstance().generateSql(new InitializeDatabaseChangeLogLockTableStatement(), postgres(17))*.toSql()

        then:
        sql.any { it.startsWith("INSERT INTO databasechangeloglock") }
        sql.every { !it.contains("OVERRIDING") }
    }

    def "a batch of inserts has the clause once, in the header"() {
        given:
        def set = new InsertSetStatement(null, null, "person")
        set.addInsertStatement(insert(1))
        set.addInsertStatement(insert(2))

        when:
        def sql = new InsertSetGenerator().generateSql(set, postgres(17), null)

        then:
        sql.length == 1
        sql[0].toSql().replaceAll("\\s+", " ") ==~ /INSERT INTO person \(id\) OVERRIDING SYSTEM VALUE VALUES \(1\) ?, ?\(2\);?/
    }

    def "insert or update has the clause in the insert part"() {
        given:
        def statement = new InsertOrUpdateStatement(null, null, "person", "id")
        statement.addColumnValue("id", 1)
        statement.addColumnValue("name", "a")

        expect:
        new InsertOrUpdateGeneratorPostgres().generateSql(statement, postgres(17), null)[0].toSql()
                .contains("INSERT INTO person (id, name) OVERRIDING SYSTEM VALUE VALUES (1, 'a');")
    }

    @Unroll
    def "prepared insert on #description"() {
        given:
        def statement = new InsertExecutablePreparedStatement(database as Database, null, null, "person",
                [new ColumnConfig().setName("id").setValueNumeric(1)], null, null)

        expect:
        statement.generateSql([]) == expected

        where:
        description          | database         | expected
        "PostgreSQL 9"       | postgres(9)      | "INSERT INTO person(id) VALUES(?)"
        "PostgreSQL 17"      | postgres(17)     | "INSERT INTO person(id) OVERRIDING SYSTEM VALUE VALUES(?)"
        "an unknown version" | postgres(null)   | "INSERT INTO person(id) VALUES(?)"
        "H2"                 | new H2Database() | "INSERT INTO person(id) VALUES(?)"
    }
}
