package liquibase.util

import liquibase.change.core.RawSQLChange
import liquibase.exception.UnexpectedLiquibaseException
import spock.lang.Specification
import spock.lang.Unroll

class UtilMiscCoverageTest extends Specification {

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
}
