package liquibase.change.core

import liquibase.Scope
import liquibase.database.core.H2Database
import liquibase.sdk.resource.MockResourceAccessor
import spock.lang.Specification

class CreateViewPathOnlyBugFixRegressionTest extends Specification {

    def "file-backed createView passes change validation"() {
        given:
        def change = new CreateViewChange()
        change.setViewName("v")
        change.setPath("viewTest.sql")
        def accessor = new MockResourceAccessor(["viewTest.sql": "select 1"])

        when:
        def errors = Scope.child([(Scope.Attr.resourceAccessor.name()): accessor], {
            return change.validate(new H2Database())
        } as Scope.ScopedRunnerWithReturn)

        then:
        !errors.hasErrors()
    }
}
