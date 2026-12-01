package liquibase.command.core.init

import spock.lang.Specification
import spock.lang.Unroll

class InitGettersBugFixRegressionTest extends Specification {

    @Unroll
    def "filename getter rejects empty input '#input'"() {
        when:
        new FilenameGetter().validate(input)

        then:
        def error = thrown(IllegalArgumentException)
        error.message.contains("cannot be empty")

        where:
        input << [null, "", "   "]
    }

    @Unroll
    def "directory getter rejects empty input '#input'"() {
        when:
        new DirectoryGetter().validate(input)

        then:
        def error = thrown(IllegalArgumentException)
        error.message.contains("cannot be empty")

        where:
        input << [null, "", "   "]
    }

    def "filename getter still accepts a plain filename"() {
        expect:
        new FilenameGetter().validate("example-changelog")
    }
}
