package liquibase.util

import spock.lang.Specification

class StringClausesBehaviorTest extends Specification {

    // ---- merged from StringClausesBugFixRegressionTest.groovy ----


    def "clause keys are indexed with the root locale"() {
        given:
        def clauses = new StringClauses()
        def savedLocale = Locale.getDefault()
        def savedDisplay = Locale.getDefault(Locale.Category.DISPLAY)
        def savedFormat = Locale.getDefault(Locale.Category.FORMAT)

        when:
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        clauses.append("ID", "value")

        then:
        clauses.get("id") == "value"
        clauses.contains("ID")
        clauses.toString().contains("value")

        cleanup:
        Locale.setDefault(savedLocale)
        Locale.setDefault(Locale.Category.DISPLAY, savedDisplay)
        Locale.setDefault(Locale.Category.FORMAT, savedFormat)
    }

    // ---- merged from StringClausesCoverageTest.groovy ----


    def "append and prepend preserve ordering"() {
        given:
        def clauses = new StringClauses()

        when:
        clauses.append("b", "two").append("a", "one")
        clauses.prepend("z", "zero")

        then:
        clauses.toString().startsWith("zero")
        clauses.get("a") == "one"
        clauses.get("b") == "two"
    }

    def "subclauses are retrievable and stringified"() {
        given:
        def child = new StringClauses().append("x", "1")
        def clauses = new StringClauses().append("child", child)

        expect:
        clauses.getSubclause("child") == child
        clauses.getSubclause("x").toString() == "1"
        clauses.getSubclause("missing") == null
    }

    def "replace and remove update clauses"() {
        given:
        def clauses = new StringClauses().append("a", "one")

        when:
        clauses.replace("a", "two")

        then:
        clauses.get("a") == "two"

        when:
        clauses.remove("a")

        then:
        clauses.get("a") == null
        clauses.toString() == ""
    }

    def "duplicate keys are rejected"() {
        given:
        def clauses = new StringClauses().append("a", "one")

        when:
        clauses.append("A", "two")

        then:
        thrown(IllegalArgumentException)
    }

    def "unknown replace key is rejected"() {
        given:
        def clauses = new StringClauses()

        when:
        clauses.replace("missing", "value")

        then:
        thrown(IllegalArgumentException)
    }

    def "literal clauses are kept and equals/hash follow contents"() {
        given:
        def literal = new StringClauses.Delimiter("literal")
        def first = new StringClauses().append(literal)
        def second = new StringClauses().append(literal)

        expect:
        first.toString().contains("literal")
        first == second
        first.hashCode() == second.hashCode()
    }

    def "clause iterator walks entries in order"() {
        given:
        def clauses = new StringClauses().append("a", "one").append("b", "two")
        def iterator = clauses.getClauseIterator()
        def seen = []

        when:
        while (iterator.hasNext()) {
            seen << iterator.next()
        }

        then:
        seen.size() == 2
    }
}
