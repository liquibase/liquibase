package liquibase.util

import spock.lang.Specification

class ObjectUtilEnumLocaleBugFixRegressionTest extends Specification {

    private enum TestEnum {
        LINEAR, OTHER
    }

    def "enum conversion is independent of the turkish locale"() {
        given:
        def savedLocale = Locale.getDefault()

        when:
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        def value = ObjectUtil.convert("linear", TestEnum.class)

        then:
        value == TestEnum.LINEAR

        cleanup:
        Locale.setDefault(savedLocale)
    }
}
