package liquibase.util

import spock.lang.Specification

class StringUtilKabobBugFixRegressionTest extends Specification {

    def "single-character names are lowercased like longer names"() {
        expect:
        StringUtil.toKabobCase("A") == "a"
        StringUtil.toKabobCase("a") == "a"
        StringUtil.toKabobCase("AbC") == "ab-c"
    }
}
