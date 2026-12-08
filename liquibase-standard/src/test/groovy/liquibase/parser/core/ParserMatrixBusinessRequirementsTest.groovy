package liquibase.parser.core

import liquibase.changelog.ChangeLogParameters
import liquibase.database.core.H2Database
import liquibase.exception.UnknownChangelogFormatException
import liquibase.parser.ChangeLogParserFactory
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification
import spock.lang.Unroll

class ParserMatrixBusinessRequirementsTest extends Specification {

    @Unroll
    def "parser factory accepts #file and preserves changeset metadata"() {
        given:
        def accessor = new ClassLoaderResourceAccessor()
        def database = new H2Database()
        def path = "liquibase/parser/core/matrix/" + file

        when:
        def changeLog = ChangeLogParserFactory.getInstance()
                .getParser(path, accessor)
                .parse(path, new ChangeLogParameters(database), accessor)

        then:
        changeLog.changeSets.size() == 1
        changeLog.changeSets[0].id == "1"
        changeLog.changeSets[0].author == "parser"
        changeLog.changeSets[0].contextFilter.toString() == "test"
        changeLog.changeSets[0].labels.toString() == "v1"

        where:
        file << ["changelog.xml", "changelog.yaml", "changelog.json", "changelog.sql"]
    }

    def "unknown extension fails cleanly"() {
        when:
        ChangeLogParserFactory.getInstance().getParser("unknown.txt", new ClassLoaderResourceAccessor())

        then:
        thrown(UnknownChangelogFormatException)
    }
}
