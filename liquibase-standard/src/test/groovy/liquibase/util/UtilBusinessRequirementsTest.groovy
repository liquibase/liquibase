package liquibase.util

import liquibase.exception.DateParseException
import spock.lang.Specification
import spock.lang.Unroll

class UtilBusinessRequirementsTest extends Specification {

    def "expression matcher evaluates booleans, and/or/not and grouping"() {
        expect:
        ExpressionMatcher.matches(":TRUE", [])
        !ExpressionMatcher.matches(":FALSE", ["a"])
        ExpressionMatcher.matches("a", ["A"])
        ExpressionMatcher.matches("a or b", ["b"])
        ExpressionMatcher.matches("a and b", ["a", "b"])
        !ExpressionMatcher.matches("a and b", ["a"])
        ExpressionMatcher.matches("(a and b) or c", ["c"])
        ExpressionMatcher.matches("!a", [])
        ExpressionMatcher.matches("not a", ["b"])
        ExpressionMatcher.matches("nocontexts", [])
        !ExpressionMatcher.matches("nocontexts", ["test"])
    }

    @Unroll
    def "now/today parser recognizes #value as temporal input"() {
        expect:
        NowAndTodayUtil.isNowOrTodayFormat(value)
        NowAndTodayUtil.doNowOrToday(value, columnType) != null

        where:
        value       | columnType
        "now"       | "timestamp"
        "NOW+5m"  | "datetime"
        "today"     | "date"
        "TODAY-1" | "date"
    }

    def "now/today parser rejects unsupported column types"() {
        when:
        NowAndTodayUtil.doNowOrToday("now", "interval")

        then:
        thrown(DateParseException)
    }

    def "now/today parser ignores ordinary values"() {
        expect:
        !NowAndTodayUtil.isNowOrTodayFormat("2020-01-01")
        NowAndTodayUtil.doNowOrToday("2020-01-01", "date") == null
    }

    def "iso date format round-trips date, time and timestamp values"() {
        given:
        def format = new ISODateFormat()
        def timestamp = java.sql.Timestamp.valueOf("2020-01-02 03:04:05.123")

        when:
        def timestampText = format.format(timestamp)
        def parsedTimestamp = format.parse(timestampText)

        then:
        timestampText.startsWith("2020-01-02T03:04:05.123")
        parsedTimestamp instanceof java.sql.Timestamp
        ((java.sql.Timestamp) parsedTimestamp).toLocalDateTime().withNano(0) ==
                java.time.LocalDateTime.of(2020, 1, 2, 3, 4, 5)
        format.format((java.util.Date) null) == null
        format.parse(null) == null
    }

    def "library info sorts by file path"() {
        given:
        def first = new VersionUtils.LibraryInfo(file: new File("/a.jar"), vendor: "v", name: "a", version: "1")
        def second = new VersionUtils.LibraryInfo(file: new File("/b.jar"), vendor: "v", name: "b", version: "1")

        expect:
        first.compareTo(second) < 0
        second.compareTo(first) > 0
    }
}
