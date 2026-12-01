package liquibase.integration.commandline

import liquibase.CatalogAndSchema
import liquibase.Scope
import liquibase.database.core.H2Database
import liquibase.database.jvm.JdbcConnection
import liquibase.diff.output.DiffOutputControl
import liquibase.statement.core.RawSqlStatement
import liquibase.executor.ExecutorService
import spock.lang.Specification

import java.sql.DriverManager

class CommandLineUtilsBugFixRegressionTest extends Specification {

    def "generate changelog accepts a null schema array"() {
        given:
        def connection = DriverManager.getConnection("jdbc:h2:mem:cli_null_schemas;DB_CLOSE_DELAY=0")
        def database = new H2Database()
        database.setConnection(new JdbcConnection(connection))
        def executor = Scope.getCurrentScope().getSingleton(ExecutorService).getExecutor("jdbc", database)
        executor.execute(new RawSqlStatement("CREATE TABLE cli_table (id INT)"))
        def output = File.createTempFile("cli-null-schemas", ".xml")
        output.delete()

        when:
        CommandLineUtils.doGenerateChangeLog(output.absolutePath, database, null as CatalogAndSchema[],
                null, "author", null, null, new DiffOutputControl(), false,
                null, null)

        then:
        output.exists()
        output.text.toLowerCase().contains("cli_table")

        cleanup:
        output.delete()
        connection.close()
    }
}
