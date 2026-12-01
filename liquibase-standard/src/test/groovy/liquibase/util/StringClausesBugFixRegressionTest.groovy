package liquibase.util

import spock.lang.Specification

class StringClausesBugFixRegressionTest extends Specification {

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
}
