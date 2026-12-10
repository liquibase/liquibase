package liquibase.change.core

import liquibase.database.core.MockDatabase

import spock.lang.Specification

class ChangeCoreBugFixRegressionTest extends Specification {

    def "os matching ignores case and uses the os name prefix"() {
        given:
        def change = new ExecuteShellCommandChange()
        change.setOs([System.getProperty("os.name").toLowerCase()])

        when:
        change.finishInitialization()

        then:
        change.shouldRunOnOs()
    }

    def "detached relative sqlFile rejects external paths when external paths are disabled"() {
        given:
        def change = new SQLFileChange()
        change.setPath("classpath:/secret.sql")
        change.setRelativeToChangelogFile(true)

        when:
        def errors = liquibase.Scope.child(
                [(liquibase.GlobalConfiguration.ALLOW_EXTERNAL_CHANGELOG_PATHS.getKey()): false],
                { change.validate(new MockDatabase()) } as liquibase.Scope.ScopedRunnerWithReturn)

        then:
        errors.errorMessages.any { it.contains("allowExternalChangelogPaths=false") }
    }

    def "sqlFile validation with a relative path does not require a changeset"() {
        given:
        def change = new SQLFileChange()
        change.setPath("does-not-exist.sql")
        change.setRelativeToChangelogFile(true)

        when:
        def errors = change.validate(new MockDatabase())

        then:
        noExceptionThrown()
        errors != null
    }
}
