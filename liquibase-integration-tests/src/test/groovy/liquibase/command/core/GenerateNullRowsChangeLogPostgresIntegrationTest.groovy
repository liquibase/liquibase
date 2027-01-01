package liquibase.command.core

import liquibase.Scope
import liquibase.command.util.CommandUtil
import liquibase.extension.testing.testsystem.DatabaseTestSystem
import liquibase.extension.testing.testsystem.TestSystemFactory
import liquibase.extension.testing.testsystem.spock.LiquibaseIntegrationTest
import spock.lang.Shared
import spock.lang.Specification
import spock.lang.Unroll

@LiquibaseIntegrationTest
class GenerateNullRowsChangeLogPostgresIntegrationTest extends Specification {
    @Shared
    private DatabaseTestSystem db = (DatabaseTestSystem) Scope.getCurrentScope().getSingleton(TestSystemFactory.class).getTestSystem("postgresql")

    @Unroll
    def "Exported rows with NULLs load again unchanged (#format, preserveNullValues=#preserveNullValues)"() {
        given:
        def outputFileName = "target/test-classes/null-rows-output.postgresql." + format
        db.executeSql("create table only_nulls (a varchar(10), b varchar(10))")
        db.executeSql("insert into only_nulls values (null, null)")
        db.executeSql("create table no_text (n int, d date, note varchar(10))")
        db.executeSql("insert into no_text values (5, date '2024-01-02', null)")
        db.executeSql("create table with_default (id int, s varchar(10) default 'abc')")
        db.executeSql("insert into with_default values (1, null)")
        def expected = readRows()

        when:
        CommandUtil.runGenerateChangelog(db, outputFileName, preserveNullValues)
        CommandUtil.runDropAll(db)
        CommandUtil.runUpdate(db, outputFileName)

        then:
        expected == [[[null, null]], [[5, "2024-01-02", null]], [[1, null]]]
        readRows() == expected

        cleanup:
        new File(outputFileName).delete()

        where:
        [format, preserveNullValues] << [["xml", "json", "sql"], [true, false]].combinations()
    }

    private List readRows() {
        return ["select a, b from only_nulls", "select n, d::text, note from no_text", "select id, s from with_default"].collect { query ->
            def connection = db.getConnection()
            def resultSet = connection.createStatement().executeQuery(query)
            def rows = []
            while (resultSet.next()) {
                rows << (1..resultSet.metaData.columnCount).collect { resultSet.getObject(it) }
            }
            resultSet.close()
            return rows
        }
    }
}