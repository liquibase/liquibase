package liquibase.util

import spock.lang.Specification
import spock.lang.Unroll

class StringUtilCaseCoverageTest extends Specification {

    @Unroll
    def "kabob case converts '#input' to '#expected'"() {
        expect:
        StringUtil.toKabobCase(input) == expected

        where:
        input      | expected
        null       | null
        "a"        | "a"
        "A"        | "a"
        "AB"       | "a-b"
        "abcDef"   | "abc-def"
        "abc-Def"  | "abc--def"
    }

    @Unroll
    def "camel case converts '#input' to '#expected'"() {
        expect:
        StringUtil.toCamelCase(input) == expected

        where:
        input      | expected
        null       | null
        "a-b"      | "aB"
        "a_b"      | "aB"
        "a--b"     | "aB"
        "abc"      | "abc"
    }
}

class StringUtilWrapCoverageTest extends Specification {

    def "null input stays null"() {
        expect:
        StringUtil.wrap(null, 10, 0) == null
    }

    def "short input is returned unchanged"() {
        expect:
        StringUtil.wrap("abc", 10, 0) == "abc"
    }

    def "long input wraps without losing content"() {
        when:
        def result = StringUtil.wrap("one two three four five", 8, 2)

        then:
        result.contains(System.lineSeparator())
        result.readLines().every { !it.trim().isEmpty() }
        result.readLines().collect { it.trim() }.join(" ") == "one two three four five"
    }

    def "long unbroken tokens are preserved"() {
        when:
        def result = StringUtil.wrap("abcdefghijklmnop", 5, 0)

        then:
        result == "abcdefghijklmnop"
    }
}
