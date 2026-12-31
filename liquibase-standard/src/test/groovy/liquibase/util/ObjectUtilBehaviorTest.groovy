package liquibase.util

import spock.lang.Specification
import spock.lang.Unroll

class ObjectUtilBehaviorTest extends Specification {

    // ---- merged from ObjectUtilEnumLocaleBugFixRegressionTest.groovy ----


    private enum TestEnum {
        LINEAR, OTHER
    }

    def "enum conversion is independent of the turkish locale"() {
        given:
        def savedLocale = Locale.getDefault()

        when:
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        def value = ObjectUtil.convert("linear", TestEnum.class)

        then:
        value == TestEnum.LINEAR

        cleanup:
        Locale.setDefault(savedLocale)
    }

    // ---- merged from ObjectUtilEnumCoverageTest.groovy ----


    private enum TestEnumLocale {
        LINEAR, OTHER
    }

    def "enum lookup is case-insensitive"() {
        expect:
        ObjectUtil.convert("linear", TestEnumLocale.class) == TestEnumLocale.LINEAR
        ObjectUtil.convert("LiNeAr", TestEnumLocale.class) == TestEnumLocale.LINEAR
    }

    def "invalid enum values report the accepted constants"() {
        when:
        ObjectUtil.convert("missing", TestEnumLocale.class, "mode")

        then:
        IllegalArgumentException error = thrown()
        error.message.contains("mode")
        error.message.contains("LINEAR")
        error.message.contains("OTHER")
    }

    // ---- merged from ObjectUtilLeadingZeroBugFixRegressionTest.groovy ----


    @Unroll
    def "leading-zero '#value' converts as decimal #expected"() {
        expect:
        ObjectUtil.convert(value, Integer.class) == expected
        ObjectUtil.convert(value, Long.class) == expected.longValue()
        ObjectUtil.convert(value, Byte.class) == expected.byteValue()
        ObjectUtil.convert(value, Short.class) == expected.shortValue()

        where:
        value  | expected
        "010"  | 10
        "08"   | 8
        "0"    | 0
        "+010" | 10
        "-010" | -10
        "+08"  | 8
        "-08"  | -8
    }

    def "out-of-range integral strings raise overflow"() {
        when:
        ObjectUtil.convert("256", Byte.class)

        then:
        thrown(IllegalArgumentException)
    }

    def "hex prefixes stay hexadecimal"() {
        expect:
        ObjectUtil.convert("0x10", Integer.class) == 16
    }

    // ---- merged from ObjectUtilOverflowCoverageTest.groovy ----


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
