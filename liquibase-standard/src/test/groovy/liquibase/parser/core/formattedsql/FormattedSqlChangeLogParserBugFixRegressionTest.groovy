package liquibase.parser.core.formattedsql

import spock.lang.Specification

class FormattedSqlChangeLogParserBugFixRegressionTest extends Specification {

    def "supportsExtension is null-safe"() {
        given:
        def parser = new FormattedSqlChangeLogParser()

        expect:
        !parser.supportsExtension(null)
        parser.supportsExtension("changelog.SQL")
    }
}
