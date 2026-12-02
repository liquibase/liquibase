package liquibase.util

import spock.lang.Specification
import spock.lang.Unroll

class UtilBugFixRegressionTest extends Specification {

    @Unroll
    def "splitToChunks rejects chunk size #size"() {
        when:
        StringUtil.splitToChunks("abcdef", size)

        then:
        thrown(IllegalArgumentException)

        where:
        size << [0, -1]
    }

    def "limitSize rejects a maxLength smaller than the ellipsis"() {
        when:
        StringUtil.limitSize("abcdef", 2)

        then:
        thrown(IllegalArgumentException)
    }
}
