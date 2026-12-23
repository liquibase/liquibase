package liquibase.parser.core.yaml

import liquibase.changelog.ChangeLogParameters
import liquibase.exception.ChangeLogParseException
import liquibase.sdk.resource.MockResourceAccessor
import spock.lang.Specification

class YamlChangeLogParserBugFixRegressionTest extends Specification {

    def "empty yaml changelog reports a missing databaseChangeLog node"() {
        given:
        def accessor = new MockResourceAccessor(["empty.yaml": "- changeSet:\n"])

        when:
        new YamlChangeLogParser().parse("empty.yaml", new ChangeLogParameters(), accessor)

        then:
        def error = thrown(ChangeLogParseException)
        error.message.contains("Could not find databaseChangeLog node")
    }
}
