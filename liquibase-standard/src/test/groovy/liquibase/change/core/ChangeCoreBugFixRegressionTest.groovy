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
