package liquibase.util

import spock.lang.Specification

class StringUtilEscapeHtmlBugFixRegressionTest extends Specification {

    def "html metacharacters are escaped"() {
        expect:
        StringUtil.escapeHtml("<a href=\"x\">&'") == "&lt;a href=&quot;x&quot;&gt;&amp;&#39;"
    }
}
