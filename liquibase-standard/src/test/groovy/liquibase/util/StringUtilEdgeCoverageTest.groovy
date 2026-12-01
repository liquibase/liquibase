package liquibase.util

import spock.lang.Specification
import spock.lang.Unroll

class StringUtilEdgeCoverageTest extends Specification {

    @Unroll
    def "splitToChunks splits '#input' into chunks of #size"() {
        expect:
        StringUtil.splitToChunks(input, size) == expected

        where:
        input       | size | expected
        "abcdef"    | 2    | ["ab", "cd", "ef"]
        "abcdefg"   | 3    | ["abc", "def", "g"]
        "abc"       | 10   | ["abc"]
        ""          | 4    | [""]
        "abcdef"    | 6    | ["abcdef"]
    }

    @Unroll
    def "splitToChunks rejects chunk size #size"() {
        when:
        StringUtil.splitToChunks("abc", size)

        then:
        def exception = thrown(IllegalArgumentException)
        exception.message.contains("chunkSize")

        where:
        size << [0, -1, -100]
    }

    @Unroll
    def "limitSize truncates '#input' to #maxLength"() {
        expect:
        StringUtil.limitSize(input, maxLength) == expected

        where:
        input     | maxLength | expected
        null      | 10        | null
        "abcdef"  | 10        | "abcdef"
        "abcdef"  | 6         | "abcdef"
        "abcdef"  | 5         | "ab..."
        "abcdef"  | 3         | "..."
        "abc"     | 3         | "abc"
    }

    def "limitSize rejects a maxLength below the ellipsis width"() {
        when:
        StringUtil.limitSize("abcdef", 2)

        then:
        def exception = thrown(IllegalArgumentException)
        exception.message.contains("maxLength")
    }

    @Unroll
    def "isMinimumVersion handles each version component"() {
        expect:
        StringUtil.isMinimumVersion(minimum, major, minor, patch) == expected

        where:
        minimum | major | minor | patch | expected
        "5.6.4" | 5     | 6     | 4     | true
        "5.6.4" | 5     | 6     | 3     | false
        "5.6.4" | 5     | 5     | 9     | false
        "5.6.4" | 4     | 9     | 9     | false
        "5.6.4" | 6     | 0     | 0     | true
        "5.6.4" | 5     | 6     | 5     | true
        "5"     | 5     | 0     | 0     | true
    }

    @Unroll
    def "pad and leftPad fill to the requested width"() {
        expect:
        StringUtil.pad(input, width) == padded
        StringUtil.leftPad(input, width) == leftPadded

        where:
        input | width | padded | leftPadded
        "ab"  | 5     | "ab   " | "   ab"
        "abcde" | 3   | "abcde" | "abcde"
        "  ab  " | 4 | "ab  "  | "  ab"
    }

    @Unroll
    def "escapeHtml escapes non-ascii characters"() {
        expect:
        StringUtil.escapeHtml(input) == expected

        where:
        input      | expected
        null       | null
        "abc"      | "abc"
        "\u00e4"   | "&#228;"
        "a\u20acb" | "a&#8364;b"
    }

    @Unroll
    def "processMultiLineSQL splits statements and keeps or strips comments"() {
        when:
        def result = StringUtil.processMultiLineSQL(sql, stripComments, splitStatements, endDelimiter)

        then:
        result as List == expected

        where:
        sql                                      | stripComments | splitStatements | endDelimiter | expected
        "select 1;"                              | false         | true            | ";"          | ["select 1"]
        "select 1;\nselect 2;"                   | false         | true            | ";"          | ["select 1", "select 2"]
        "select 1 -- comment\n;"                 | true          | true            | ";"          | ["select 1"]
        "select 1 /* comment */;"                | false         | true            | ";"          | ["select 1 /* comment */"]
        "select 1"                               | false         | false           | null         | ["select 1"]
    }

    def "wrap keeps long words but wraps on spaces"() {
        given:
        def wrapped = StringUtil.wrap("one two three four five", 8, 2)

        expect:
        wrapped.contains("\n")
        wrapped.replaceAll("\\s+", " ").trim() == "one two three four five"
    }

    def "repeat handles zero and positive counts"() {
        expect:
        StringUtil.repeat("ab", 0) == ""
        StringUtil.repeat("ab", 3) == "ababab"
    }

    @Unroll
    def "last block comment for '#sql'"() {
        expect:
        StringUtil.getLastBlockComment(sql) == expected

        where:
        sql                                | expected
        "select 1 /* one */ /* two */"     | "/* two */"
        "select 1 /* one */   "            | "/* one */   "
        "select 1 /* unterminated"         | null
    }

    @Unroll
    def "last line comment for '#sql'"() {
        expect:
        StringUtil.getLastLineComment(sql) == expected

        where:
        sql                                | expected
        "select 1 -- one"                  | "-- one"
        "select 1\n-- two"                 | "-- two"
        "select 1"                         | null
    }
}
