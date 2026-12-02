package liquibase.command.core.helpers

import liquibase.Scope
import liquibase.database.DatabaseConnection
import liquibase.database.core.MockDatabase
import liquibase.license.LicenseTrackingArgs
import spock.lang.Specification

class CommandHelperBugFixRegressionTest extends Specification {

    def "license usage logging tolerates a database without a connection"() {
        given:
        def database = new MockDatabase() {
            @Override
            DatabaseConnection getConnection() {
                return null
            }
        }
        def step = new DbUrlConnectionCommandStep()

        when:
        Scope.child([(LicenseTrackingArgs.ENABLED.getKey()): true,
                     (Scope.Attr.licenseTrackList.name()): new liquibase.license.LicenseTrackList()], {
            step.logLicenseUsage(null, database, true, false)
        } as Scope.ScopedRunner)

        then:
        noExceptionThrown()
    }
}
