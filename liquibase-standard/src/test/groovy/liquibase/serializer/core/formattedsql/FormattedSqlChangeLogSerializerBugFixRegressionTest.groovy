package liquibase.serializer.core.formattedsql

import liquibase.changelog.ChangeLogParameters
import liquibase.changelog.ChangeSet
import liquibase.parser.core.formattedsql.FormattedSqlChangeLogParser
import liquibase.resource.ResourceAccessor
import liquibase.test.JUnitResourceAccessor
import spock.lang.Specification

class FormattedSqlChangeLogSerializerBugFixRegressionTest extends Specification {

    def "changeset header tolerates a null author and parses back"() {
        given:
        def changeSet = new ChangeSet("1", null, false, false, "changelog.h2.sql", null, null, null)
        def builder = new StringBuilder("--liquibase formatted sql\n\n")

        when:
        new FormattedSqlChangeLogSerializer().createChangeSetInfo(changeSet, builder)
        builder.append("\nselect 1;\n")
        def parser = new StringParser(builder.toString())
        def parsed = parser.parse("changelog.h2.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        builder.toString().contains("-- changeset generated:1")
        parsed.changeSets[0].author == "generated"
    }

    def "non-null authors are normalized without changing their stored value"() {
        given:
        def changeSet = new ChangeSet("1", " alice ", false, false, "changelog.h2.sql", null, null, null)
        def builder = new StringBuilder()

        when:
        new FormattedSqlChangeLogSerializer().createChangeSetInfo(changeSet, builder)

        then:
        builder.toString().contains("-- changeset _alice_:1")
    }

    private static class StringParser extends FormattedSqlChangeLogParser {
        private final String text

        StringParser(String text) {
            this.text = text
        }

        @Override
        protected InputStream openChangeLogFile(String physicalChangeLogLocation, ResourceAccessor resourceAccessor) {
            return new ByteArrayInputStream(text.getBytes())
        }
    }
}
