package liquibase.util

import spock.lang.Specification
import spock.lang.Unroll

class StringUtilEscapeHtmlCoverageTest extends Specification {

    @Unroll
    def "escapes '#input'"() {
        expect:
        StringUtil.escapeHtml(input) == expected

        where:
        input | expected
        null  | null
        ""    | ""
        "&"   | "&amp;"
        "<"   | "&lt;"
        ">"   | "&gt;"
        '"'   | "&quot;"
        "'"   | "&#39;"
        "ab¢" | "ab&#162;"
    }
}
