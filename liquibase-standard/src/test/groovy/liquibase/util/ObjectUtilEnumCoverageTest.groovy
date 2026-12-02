package liquibase.util

import spock.lang.Specification

class ObjectUtilEnumCoverageTest extends Specification {

    private enum TestEnum {
        LINEAR, OTHER
    }

    def "enum lookup is case-insensitive"() {
        expect:
        ObjectUtil.convert("linear", TestEnum.class) == TestEnum.LINEAR
        ObjectUtil.convert("LiNeAr", TestEnum.class) == TestEnum.LINEAR
    }

    def "invalid enum values report the accepted constants"() {
        when:
        ObjectUtil.convert("missing", TestEnum.class, "mode")

        then:
        IllegalArgumentException error = thrown()
        error.message.contains("mode")
        error.message.contains("LINEAR")
        error.message.contains("OTHER")
    }
}
