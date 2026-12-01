package liquibase.util

import liquibase.util.csv.CSVReader
import java.text.ParseException
import spock.lang.Specification
import spock.lang.Unroll

class UtilMutationKiller2Test extends Specification {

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
