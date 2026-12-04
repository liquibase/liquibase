package liquibase.util

import liquibase.exception.UnexpectedLiquibaseException
import spock.lang.Specification
import spock.lang.Unroll

import java.sql.Timestamp
import java.util.concurrent.atomic.AtomicInteger

class UtilMutationKillerTest extends Specification {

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
}
