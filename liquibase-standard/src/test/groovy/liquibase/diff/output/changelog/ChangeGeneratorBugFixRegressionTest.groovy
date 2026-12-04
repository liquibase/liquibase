package liquibase.diff.output.changelog

import liquibase.diff.output.changelog.core.ChangedIndexChangeGenerator
import spock.lang.Specification

class ChangeGeneratorBugFixRegressionTest extends Specification {

    def "schema-value doctor does not read past a trailing dollar"() {
        given:
        def generator = new ChangedIndexChangeGenerator()
        def method = AbstractChangeGenerator.getDeclaredMethod("doctor", String)
        method.setAccessible(true)

        expect:
        method.invoke(generator, '$') == '$'
        method.invoke(generator, '${env.schema}') == '${env#|#schema}'
    }
}
