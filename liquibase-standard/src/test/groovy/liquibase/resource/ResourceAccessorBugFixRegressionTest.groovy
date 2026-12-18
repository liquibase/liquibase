package liquibase.resource

import spock.lang.Specification

class ResourceAccessorBugFixRegressionTest extends Specification {

    def "search options accept a null ends-with filter"() {
        given:
        def options = new ResourceAccessor.SearchOptions()

        when:
        options.setTrimmedEndsWithFilter(null)

        then:
        options.getEndsWithFilter() == null
        !options.endsWithFilterIsSet()
    }
}
