package liquibase.parser

import liquibase.changelog.ChangeLogParameters
import liquibase.changelog.DatabaseChangeLog
import liquibase.parser.core.yaml.YamlChangeLogParser
import liquibase.parser.core.sql.SqlChangeLogParser
import liquibase.sdk.resource.MockResourceAccessor
import spock.lang.Specification

class ParserCoverageTest extends Specification {

    def "yaml parser loads a databaseChangeLog with a changeset"() {
        given:
        def accessor = new MockResourceAccessor(["changelog.yaml": '''
databaseChangeLog:
  - changeSet:
      id: 1
      author: author
      changes:
        - createTable:
            tableName: t
'''])

        when:
        def changeLog = new YamlChangeLogParser().parse("changelog.yaml", new ChangeLogParameters(), accessor)

        then:
        changeLog != null
        changeLog.changeSets.size() == 1
        changeLog.changeSets[0].id == "1"
    }

    def "yaml parser expands a property before loading"() {
        given:
        def accessor = new MockResourceAccessor(["changelog.yaml": '''
databaseChangeLog:
  - property:
      name: tbl
      value: my_table
  - changeSet:
      id: 1
      author: author
      changes:
        - createTable:
            tableName: ${tbl}
'''])

        when:
        def changeLog = new YamlChangeLogParser().parse("changelog.yaml", new ChangeLogParameters(), accessor)

        then:
        changeLog != null
        changeLog.changeSets[0].changes[0].tableName == "my_table"
    }

    def "yaml parser rejects a missing databaseChangeLog node"() {
        given:
        def accessor = new MockResourceAccessor(["changelog.yaml": "foo: bar\n"])

        when:
        new YamlChangeLogParser().parse("changelog.yaml", new ChangeLogParameters(), accessor)

        then:
        def error = thrown(liquibase.exception.ChangeLogParseException)
        error.message.contains("Could not find databaseChangeLog node")
    }

    def "sql parser wraps a sql file in a new changeset"() {
        given:
        def accessor = new MockResourceAccessor(["changelog.sql": "SELECT 1;\n"])

        when:
        def changeLog = new SqlChangeLogParser().parse("changelog.sql", new ChangeLogParameters(), accessor)

        then:
        changeLog.changeSets.size() == 1
        changeLog.changeSets[0].author == "includeAll"
        changeLog.changeSets[0].changes.size() == 1
    }

    def "sql parser reports an empty file"() {
        given:
        def accessor = new MockResourceAccessor(["empty.sql": ""])

        when:
        new SqlChangeLogParser().parse("empty.sql", new ChangeLogParameters(), accessor)

        then:
        def error = thrown(liquibase.exception.ChangeLogParseException)
        error.message.contains("empty file")
    }
}
