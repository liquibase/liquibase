package liquibase.util

import spock.lang.Specification

class ObjectUtilOverflowCoverageTest extends Specification {

    def "byte conversion rejects out-of-range values"() {
        when:
        ObjectUtil.convert(200L, Byte.class)

        then:
        thrown(IllegalArgumentException)
    }

    def "integer conversion rejects out-of-range values"() {
        when:
        ObjectUtil.convert(Long.MAX_VALUE, Integer.class)

        then:
        thrown(IllegalArgumentException)
    }

    def "unknown class conversion reports a useful error"() {
        when:
        ObjectUtil.convert("does.not.Exist", Class.class)

        then:
        IllegalArgumentException error = thrown()
        error.message.contains("does.not.Exist")
    }

    def "collection conversion preserves list contents"() {
        given:
        def input = ["a", "b"] as Set

        when:
        def result = ObjectUtil.convert(input, List.class)

        then:
        result == ["a", "b"]
    }
}
