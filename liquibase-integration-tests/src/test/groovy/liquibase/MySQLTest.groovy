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
class MySQLTest extends Specification {

    @Shared
    private DatabaseTestSystem mysql = Scope.getCurrentScope().getSingleton(TestSystemFactory).getTestSystem("mysql") as DatabaseTestSystem

    def "verify foreignKeyExists constraint is not created again when precondition fails because it already exists"() {
        when:
        def changeLogFile = "changelogs/mysql/complete/fkep.test.changelog.xml"
        def scopeSettings = [
                (Scope.Attr.resourceAccessor.name()): new SearchPathResourceAccessor(".,target/test-classes")
        ]
        Scope.child(scopeSettings, {
            CommandScope commandScope = new CommandScope(UpdateCommandStep.COMMAND_NAME)
            commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.URL_ARG, mysql.getConnectionUrl())
            commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.USERNAME_ARG, mysql.getUsername())
            commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.PASSWORD_ARG, mysql.getPassword())
            commandScope.addArgumentValue(UpdateCountCommandStep.CHANGELOG_FILE_ARG, changeLogFile)
            commandScope.execute()
        } as Scope.ScopedRunnerWithReturn<Void>)

        then:
        noExceptionThrown()
    }

    def "verify Unique constraint is not created again when precondition fails because it already exists"() {
        when:
        def changeLogFile = "changelogs/uniqueConstraint-mysql.xml"
        def scopeSettings = [
                (Scope.Attr.resourceAccessor.name()): new SearchPathResourceAccessor(".,target/test-classes")
        ]
        Scope.child(scopeSettings, {
            CommandScope commandScope = new CommandScope(UpdateCommandStep.COMMAND_NAME)
            commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.URL_ARG, mysql.getConnectionUrl())
            commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.USERNAME_ARG, mysql.getUsername())
            commandScope.addArgumentValue(DbUrlConnectionArgumentsCommandStep.PASSWORD_ARG, mysql.getPassword())
            commandScope.addArgumentValue(UpdateCountCommandStep.CHANGELOG_FILE_ARG, changeLogFile)
            commandScope.execute()
        } as Scope.ScopedRunnerWithReturn<Void>)

        then:
        noExceptionThrown()
    }

    @Unroll
    def "columnIsNullable ignores the case of the column name: #columnName"() {
        given:
        def database = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(new JdbcConnection(mysql.getConnection()))
        mysql.executeSql("DROP TABLE IF EXISTS nullable_case")
        mysql.executeSql("CREATE TABLE nullable_case (id INT NOT NULL PRIMARY KEY, email VARCHAR(36), NickName VARCHAR(36))")

        when:
        def message = null
        try {
            new ColumnIsNullablePrecondition(tableName: "nullable_case", columnName: columnName).check(database, null, null, null)
        } catch (PreconditionFailedException e) {
            message = e.failedPreconditions[0].message
        }

        then:
        message == expected

        cleanup:
        mysql.executeSql("DROP TABLE IF EXISTS nullable_case")

        where:
        columnName | expected
        "email"    | null
        "EMAIL"    | null
        "nickname" | null
        "ID"       | "Column 'nullable_case.ID' is not nullable"
        "missing"  | "Column 'nullable_case.missing' does not exist"
    }

}
