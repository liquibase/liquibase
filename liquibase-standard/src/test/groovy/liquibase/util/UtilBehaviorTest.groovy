package liquibase.util

import java.sql.Timestamp
import java.text.ParseException
import java.util.concurrent.atomic.AtomicInteger
import liquibase.change.core.RawSQLChange
import liquibase.exception.DateParseException
import liquibase.exception.UnexpectedLiquibaseException
import liquibase.util.csv.CSVReader
import spock.lang.Specification
import spock.lang.Unroll

class UtilBehaviorTest extends Specification {

    // ---- merged from UtilBugFixRegressionTest.groovy ----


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

    // ---- merged from UtilBusinessRequirementsTest.groovy ----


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

    // ---- merged from UtilMiscCoverageTest.groovy ----


    def "setProperty writes null for an object property"() {
        given:
        def change = new RawSQLChange()
        change.setSql("select 1")

        when:
        ObjectUtil.setProperty(change, "sql", (Object) null)

        then:
        change.getSql() == null
    }

    def "setProperty coerces a string to the setter type"() {
        given:
        def change = new RawSQLChange()

        when:
        ObjectUtil.setProperty(change, "splitStatements", "false")

        then:
        !change.isSplitStatements()
    }

    def "setProperty rejects an unknown property"() {
        when:
        ObjectUtil.setProperty(new RawSQLChange(), "doesNotExist", "x")

        then:
        def exception = thrown(UnexpectedLiquibaseException)
        exception.message.contains("doesNotExist")
    }

    def "defaultIfNull returns the fallback for null and the getter value otherwise"() {
        expect:
        ObjectUtil.defaultIfNull(null, "fallback") == "fallback"
        ObjectUtil.defaultIfNull("value", "fallback") == "value"
        ObjectUtil.defaultIfNull(null, "fallback", { it.toString() }) == "fallback"
        ObjectUtil.defaultIfNull("value", "fallback", { it.toUpperCase() }) == "VALUE"
    }

    @Unroll
    def "getIntegerWithConstraints accepts #input when allowed"() {
        expect:
        ValueHandlerUtil.getIntegerWithConstraints(input, "must be one of the allowed values: ", [1, 2, 3]) == expected

        where:
        input | expected
        null  | null
        1     | 1
        "2"   | 2
    }

    def "getIntegerWithConstraints rejects a value outside the allowed set"() {
        when:
        ValueHandlerUtil.getIntegerWithConstraints(4, "must be one of the allowed values: ", [1, 2, 3])

        then:
        def exception = thrown(IllegalArgumentException)
        exception.message.contains("1, 2, 3")
    }

    def "findKeyInMapIgnoreCase returns the original key or null"() {
        given:
        def map = [CamelCase: 1, other: 2]

        expect:
        CollectionUtil.findKeyInMapIgnoreCase("camelcase", map) == "CamelCase"
        CollectionUtil.findKeyInMapIgnoreCase("MISSING", map) == null
    }

    def "java 11 check reflects the running jvm"() {
        expect:
        SystemUtil.isAtLeastJava11()
    }

    // ---- merged from UtilMutationKillerTest.groovy ----


    def "StringClauses chained mutation methods return the same instance"() {
        given:
        def clauses = new StringClauses(",", "[", "]")

        expect:
        clauses.append("a", "1").is(clauses)
        clauses.append("b", new StringClauses()).is(clauses)
        clauses.append("c").is(clauses)
        clauses.prepend("d", "4").is(clauses)
        clauses.prepend("e", new StringClauses()).is(clauses)
        clauses.prepend("f").is(clauses)
        clauses.replace("a", "11").is(clauses)
        clauses.replace("a", new StringClauses()).is(clauses)
        clauses.insertBefore("a", "x", "0").is(clauses)
        clauses.insertBefore("a", "y").is(clauses)
        clauses.insertAfter("a", "z", "2").is(clauses)
        clauses.insertAfter("a", "w").is(clauses)
    }

    def "StringClauses rejects null or blank keys"() {
        given:
        def clauses = new StringClauses()

        when:
        clauses.append(" ", "value")

        then:
        thrown(UnexpectedLiquibaseException)
    }

    def "StringClauses duplicate keys are rejected"() {
        given:
        def clauses = new StringClauses()
        clauses.append("key", "value")

        when:
        clauses.append("KEY", "other")

        then:
        thrown(IllegalArgumentException)
    }

    def "StringClauses equals compares content"() {
        given:
        def first = new StringClauses(",", "[", "]").append("a", "1")
        def second = new StringClauses(",", "[", "]").append("a", "1")

        expect:
        first == second
        first != new StringClauses(",", "[", "]").append("a", "2")
        first != new StringClauses(";", "[", "]").append("a", "1")
    }

    def "StringClauses nested lookup and iterator"() {
        given:
        def inner = new StringClauses().append("leaf", "value")
        def clauses = new StringClauses().append("nested", inner).append("top", "1")

        expect:
        clauses.getSubclause("leaf").toString() == "value"
        clauses.get("top") == "1"
        clauses.get("missing") == null

        when:
        def iterator = clauses.getClauseIterator()
        def seen = []
        while (iterator.hasNext()) {
            seen << iterator.next()
        }

        then:
        seen.size() == 2
    }

    def "SmartMap reports containment and old values"() {
        given:
        def map = new SmartMap()
        def key = "key"

        expect:
        !map.containsKey(key)
        map.put(key, "value") == null
        map.containsKey(key)
        map.put(key, "new") == "value"
        map.put(key, null) == "new"
        !map.containsKey(key)
    }

    def "SmartMap set returns itself and putAll copies entries"() {
        given:
        def map = new SmartMap()

        expect:
        map.set("b", 2).set("a", 1).is(map)
        map.get("a", Integer.class) == 1
        map.get("missing", Integer.class) == null

        when:
        def other = new SmartMap()
        other.putAll(map)

        then:
        other.get("a") == 1
        other.get("b") == 2
    }

    def "cache caches the generated value"() {
        given:
        def calls = new AtomicInteger()
        def cache = new Cache({ calls.incrementAndGet(); "value" })

        expect:
        cache.get() == "value"
        cache.get() == "value"
        calls.get() == 1
    }

    def "cache expires after the ttl"() {
        given:
        def calls = new AtomicInteger()
        def cache = new Cache({ calls.incrementAndGet() }, false, 1)

        when:
        cache.get()
        Thread.sleep(20)
        cache.get()

        then:
        calls.get() == 2
    }

    def "cache without ttl never expires"() {
        given:
        def calls = new AtomicInteger()
        def cache = new Cache({ calls.incrementAndGet() }, false, 0)

        expect:
        cache.get() == 1
        cache.get() == 1
        calls.get() == 1
    }

    def "cache can remember a permitted exception"() {
        given:
        def calls = new AtomicInteger()
        def cache = new Cache({ calls.incrementAndGet(); throw new IllegalStateException("boom") }, true)

        when:
        cache.get()

        then:
        def first = thrown(IllegalStateException)

        when:
        cache.get()

        then:
        thrown(IllegalStateException)
        calls.get() == 1
    }

    @Unroll
    def "iso date format formats '#input'"() {
        given:
        def format = new ISODateFormat()

        expect:
        format.format(date) == expected

        where:
        input                    | date                                      | expected
        "sql date"               | java.sql.Date.valueOf("2020-01-02")       | "2020-01-02"
        "sql time"               | java.sql.Time.valueOf("12:30:45")         | "12:30:45"
        "timestamp"              | Timestamp.valueOf("2020-01-02 12:30:45")  | "2020-01-02T12:30:45"
        "null"                   | null                                      | null
    }

    @Unroll
    def "iso date format parses length #length"() {
        given:
        def format = new ISODateFormat()

        expect:
        format.parse(input).toString() == expected

        where:
        input                       | length | expected
        "12:30:45"                  | 8      | "12:30:45"
        "2020-01-02"                | 10     | "2020-01-02"
        "2020-01-02 12:30:45"       | 19     | "2020-01-02 12:30:45.0"
        "2020-01-02T12:30:45"       | 19     | "2020-01-02 12:30:45.0"
    }

    def "iso date format returns null for null"() {
        expect:
        new ISODateFormat().parse(null) == null
    }

    @Unroll
    def "object conversion handles numbers, strings and booleans"() {
        expect:
        ObjectUtil.convert(input, targetClass) == expected

        where:
        input                 | targetClass  | expected
        Integer.valueOf(5)    | String.class | "5"
        "5"                   | Integer.class| 5
        ""                    | Integer.class| 0
        "5.0"                 | Integer.class| 5
        Long.valueOf(5)       | Integer.class| 5
        Integer.valueOf(5)    | Long.class   | 5L
        "true"                | Boolean.class| true
        "off"                 | Boolean.class| false
        [1, 2]                | List.class   | [1, 2]
    }

    def "object conversion rejects invalid booleans"() {
        when:
        ObjectUtil.convert("maybe", Boolean.class)

        then:
        thrown(IllegalArgumentException)
    }

    def "object conversion rejects integer overflow"() {
        when:
        ObjectUtil.convert(Long.MAX_VALUE, Integer.class)

        then:
        thrown(IllegalArgumentException)
    }

    def "md5 is stable and null-safe"() {
        expect:
        MD5Util.computeMD5((String) null) == null
        MD5Util.computeMD5("hello") == "5d41402abc4b2a76b9719d911017c592"
        MD5Util.computeMD5("hello") == MD5Util.computeMD5("hello")
    }

    def "md5 of a stream matches the string digest"() {
        expect:
        MD5Util.computeMD5(new ByteArrayInputStream("hello".getBytes("UTF-8"))) ==
                MD5Util.computeMD5("hello")
    }

    def "collection permutations expand each key"() {
        expect:
        CollectionUtil.permutations([a: [1, 2]]) == [[a: 1], [a: 2]]
        CollectionUtil.permutations([:]) == []
        CollectionUtil.permutations(null) == []
    }

    def "filename normalize normalises dot segments"() {
        expect:
        FilenameUtil.normalize("a/./b/../c.txt") == "a/c.txt"
        FilenameUtil.normalize("c.txt") == "c.txt"
        FilenameUtil.normalize("") == ""
        FilenameUtil.normalize(null) == null
    }

    def "system checks reflect the running jvm"() {
        expect:
        SystemUtil.isAtLeastJava11()
        SystemUtil.isWindows() == System.getProperty("os.name").toLowerCase().contains("win")
    }

    // ---- merged from UtilMutationKiller2Test.groovy ----


    def "table widths and unwrapped output"() {
        given:
        def table = [["a", "bb"], ["ccc", "d"]]
        def writer = new StringWriter()

        expect:
        TableOutput.computeMaxWidths(table) == [3, 2]

        when:
        TableOutput.formatUnwrappedOutput(table, true, writer)

        then:
        def output = writer.toString()
        output.contains("| a")
        output.contains("| bb")
        output.contains("| ccc")
        output.contains("+-")
    }

    def "computeMaxWidths rejects heterogeneous rows"() {
        when:
        TableOutput.computeMaxWidths([["a"], ["b", "c"]])

        then:
        thrown(RuntimeException)
    }

    def "computeMaxWidths ignores null cells"() {
        expect:
        TableOutput.computeMaxWidths([["a", null], [null, "bb"]]) == [1, 2]
    }

    def "local host helpers use the cached local address deterministically"() {
        given:
        def localHostField = NetUtil.getDeclaredField("localHost")
        localHostField.accessible = true
        def hostNameField = NetUtil.getDeclaredField("hostName")
        hostNameField.accessible = true
        def previousHost = localHostField.get(null)
        def previousName = hostNameField.get(null)
        def ipv4 = java.net.InetAddress.getByAddress("localhost", [127, 0, 0, 1] as byte[])
        def ipv6 = java.net.InetAddress.getByAddress("localhost", [0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1] as byte[])

        when:
        localHostField.set(null, ipv4)
        hostNameField.set(null, null)
        def address = NetUtil.getLocalHostAddress()
        def name = NetUtil.getLocalHostName()
        def ipv4Compatible = NetUtil.isIPV4Compatible()
        localHostField.set(null, ipv6)
        def ipv6Compatible = NetUtil.isIPV4Compatible()

        then:
        address == "127.0.0.1"
        name == "localhost"
        ipv4Compatible
        !ipv6Compatible

        cleanup:
        localHostField.set(null, previousHost)
        hostNameField.set(null, previousName)
    }

    @Unroll
    def "object conversion handles byte/short/string boundaries for #target"() {
        expect:
        ObjectUtil.convert(input, target) == expected

        where:
        input            | target       | expected
        "127"            | Byte.class   | (byte) 127
        "-128"           | Byte.class   | (byte) -128
        "32767"          | Short.class  | (short) 32767
        "-32768"         | Short.class  | (short) -32768
        "0"              | Integer.class| 0
        "10.0"           | Integer.class| 10
        [1, 2] as Object[] | List.class | [1, 2]
    }

    def "object conversion rejects byte and short overflow"() {
        when:
        ObjectUtil.convert("128", Byte.class)

        then:
        thrown(IllegalArgumentException)
    }

    def "md5 truncates very long input"() {
        given:
        def input = "a" * 600

        expect:
        MD5Util.computeMD5(input) == MD5Util.computeMD5(input)
        MD5Util.computeMD5(input).length() == 32
    }

    def "md5 stream handles larger payloads"() {
        given:
        def payload = ("b" * 50000).getBytes("UTF-8")

        expect:
        MD5Util.computeMD5(new ByteArrayInputStream(payload)) == MD5Util.computeMD5(new String(payload, "UTF-8"))
    }

    @Unroll
    def "iso date format rejects unparseable '#input'"() {
        when:
        new ISODateFormat().parse(input)

        then:
        thrown(ParseException)

        where:
        input << ["12:30:45.123"]
    }

    def "iso date format parses a generic timestamp with nanos"() {
        when:
        def parsed = new ISODateFormat().parse("2020-01-02 12:30:45.123456789")

        then:
        parsed instanceof java.sql.Timestamp
        parsed.toString().startsWith("2020-01-02 12:30:45.123")
    }

    def "StringClauses enum and literal overloads are chainable"() {
        given:
        def clauses = new StringClauses()

        when:
        clauses.append(TestKey.ONE, "1")
        clauses.append(TestKey.TWO, new StringClauses())
        clauses.prepend(TestKey.THREE, "3")
        clauses.prepend(TestKey.FOUR, new StringClauses())
        clauses.insertBefore(TestKey.ONE, TestKey.FIVE, "5")
        clauses.insertAfter(TestKey.ONE, "6")
        clauses.replace(TestKey.ONE, "7")
        clauses.replace(TestKey.ONE, new StringClauses())

        then:
        noExceptionThrown()
        clauses.get("one") == ""
    }

    def "StringClauses insert and replace reject missing keys"() {
        given:
        def clauses = new StringClauses().append("exists", "1")

        when:
        clauses.insertBefore("missing", "new", "2")

        then:
        thrown(IllegalArgumentException)

        when:
        clauses.insertAfter("missing", "new", "2")

        then:
        thrown(IllegalArgumentException)

        when:
        clauses.replace("missing", "2")

        then:
        thrown(IllegalArgumentException)
    }

    def "CSV reader returns null at end of input"() {
        given:
        def reader = new CSVReader(new StringReader("a,b\n1,2"), (char) ',', (char) '"')

        expect:
        reader.readNext() != null
        reader.readNext() != null
        reader.readNext() == null
    }

    enum TestKey {
        ONE, TWO, THREE, FOUR, FIVE
    }
}
