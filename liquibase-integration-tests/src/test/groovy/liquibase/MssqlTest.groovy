package liquibase

import liquibase.command.CommandScope
import liquibase.command.core.UpdateCommandStep
import liquibase.command.core.UpdateCountCommandStep
import liquibase.command.core.helpers.DbUrlConnectionArgumentsCommandStep
import liquibase.database.DatabaseFactory
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.PreconditionFailedException
import liquibase.extension.testing.testsystem.DatabaseTestSystem
import liquibase.extension.testing.testsystem.TestSystemFactory
import liquibase.extension.testing.testsystem.spock.LiquibaseIntegrationTest
import liquibase.precondition.core.ColumnIsNullablePrecondition
import liquibase.resource.SearchPathResourceAccessor
import spock.lang.Shared
import spock.lang.Specification
import spock.lang.Unroll

@LiquibaseIntegrationTest
class MssqlTest extends Specification {

    @Shared
    private DatabaseTestSystem mssql = Scope.getCurrentScope().getSingleton(TestSystemFactory).getTestSystem("mssql") as DatabaseTestSystem

    def "verify foreignKeyExists constraint is not created again when precondition fails because it already exists"() {
        when:
        def changeLogFile = "changelogs/mssql/complete/fkep.test.changelog.xml"
        def scopeSettings = [
                (Scope.Attr.resourceAccessor.name()): new SearchPathResourceAccessor(".,target/test-classes")
        ]
        Scope.child(scopeSettings, {
            CommandScope commandScope = new CommandScope(UpdateCommandStep.COMMAND_NAME)
            commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.URL_ARG, mssql.getConnectionUrl())
            commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.USERNAME_ARG, mssql.getUsername())
            commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.PASSWORD_ARG, mssql.getPassword())
            commandScope.addArgumentValue(UpdateCountCommandStep.CHANGELOG_FILE_ARG, changeLogFile)
            commandScope.execute()
        } as Scope.ScopedRunnerWithReturn<Void>)

        then:
        noExceptionThrown()
    }

    def "verify Unique constraint is not created again when precondition fails because it already exists"() {
        when:
        def changeLogFile = "changelogs/uniqueConstraint.xml"
        def scopeSettings = [
                (Scope.Attr.resourceAccessor.name()): new SearchPathResourceAccessor(".,target/test-classes")
        ]
        Scope.child(scopeSettings, {
            CommandScope commandScope = new CommandScope(UpdateCommandStep.COMMAND_NAME)
            commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.URL_ARG, mssql.getConnectionUrl())
            commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.USERNAME_ARG, mssql.getUsername())
            commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.PASSWORD_ARG, mssql.getPassword())
            commandScope.addArgumentValue(UpdateCountCommandStep.CHANGELOG_FILE_ARG, changeLogFile)
            commandScope.execute()
        } as Scope.ScopedRunnerWithReturn<Void>)

        then:
        noExceptionThrown()
    }

    @Unroll
    def "columnIsNullable finds computed columns: #columnName"() {
        given:
        def database = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(new JdbcConnection(mssql.getConnection()))
        mssql.executeSql("DROP TABLE IF EXISTS nullable_computed")
        mssql.executeSql("CREATE TABLE nullable_computed (id INT NOT NULL PRIMARY KEY, price INT, Total AS price * 2, fixed AS ISNULL(price, 0))")

        when:
        def message = null
        try {
            new ColumnIsNullablePrecondition(tableName: "nullable_computed", columnName: columnName).check(database, null, null, null)
        } catch (PreconditionFailedException e) {
            message = e.failedPreconditions[0].message
        }

        then:
        message == expected

        cleanup:
        mssql.executeSql("DROP TABLE IF EXISTS nullable_computed")

        where:
        columnName | expected
        "price"    | null
        "Total"    | null
        "total"    | null
        "fixed"    | "Column 'nullable_computed.fixed' is not nullable"
        "missing"  | "Column 'nullable_computed.missing' does not exist"
    }

}
