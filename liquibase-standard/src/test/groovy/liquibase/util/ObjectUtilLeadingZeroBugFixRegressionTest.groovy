package liquibase.util

import spock.lang.Specification
import spock.lang.Unroll

class ObjectUtilLeadingZeroBugFixRegressionTest extends Specification {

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
}
