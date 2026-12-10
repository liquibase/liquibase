package liquibase.serializer.core.yaml

import liquibase.changelog.ChangeSet
import spock.lang.Specification

class YamlChangeLogSerializerBugFixRegressionTest extends Specification {

    def "append adds a changeset to an existing yaml changelog"() {
        given:
        def file = File.createTempFile("yaml-append", ".yaml")
        file.text = '''databaseChangeLog:
  - changeSet:
      id: existing
      author: author
'''
        def serializer = new YamlChangeLogSerializer()
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        serializer.append(changeSet, file)

        then:
        file.text.contains("existing")
        file.text.contains("new")

        cleanup:
        file.delete()
    }

    def "unsupported scalar databaseChangeLog value fails closed"() {
        given:
        def file = File.createTempFile("yaml-scalar-root", ".yaml")
        file.text = 'databaseChangeLog: null\n'

        when:
        new YamlChangeLogSerializer().append(
                new ChangeSet("new", "author", false, false, null, null, null, null), file)

        then:
        thrown(IOException)

        cleanup:
        file.delete()
    }

    def "block append into an empty root list before the next key"() {
        given:
        def file = File.createTempFile("yaml-empty-block", ".yaml")
        file.text = 'databaseChangeLog:\nother: [1]\n'
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        new YamlChangeLogSerializer().append(changeSet, file)
        def parsed = new org.yaml.snakeyaml.Yaml().load(file.text)

        then:
        parsed.databaseChangeLog.size() == 1
        parsed.databaseChangeLog[0].changeSet.id == "new"
        parsed.other == [1]

        cleanup:
        file.delete()
    }

    def "block append inserts before the next top-level key"() {
        given:
        def file = File.createTempFile("yaml-block-other", ".yaml")
        file.text = 'metadata:\n  databaseChangeLog: []\ndatabaseChangeLog:\n  - changeSet: {id: old, author: test}\nother: [1]\n'
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        new YamlChangeLogSerializer().append(changeSet, file)
        def parsed = new org.yaml.snakeyaml.Yaml().load(file.text)

        then:
        parsed.databaseChangeLog.size() == 2
        parsed.databaseChangeLog[1].changeSet.id == "new"
        parsed.metadata.databaseChangeLog == []
        parsed.other == [1]

        cleanup:
        file.delete()
    }

    def "flow style append selects the root key, not an indented nested key"() {
        given:
        def file = File.createTempFile("yaml-flow-nested-key", ".yaml")
        file.text = 'metadata:\n  databaseChangeLog: []\ndatabaseChangeLog: []\n'
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        new YamlChangeLogSerializer().append(changeSet, file)
        def parsed = new org.yaml.snakeyaml.Yaml().load(file.text)

        then:
        parsed.databaseChangeLog.size() == 1
        parsed.databaseChangeLog[0].changeSet.id == "new"
        parsed.metadata.databaseChangeLog == []

        cleanup:
        file.delete()
    }

    def "flow style append ignores a commented-out databaseChangeLog line"() {
        given:
        def file = File.createTempFile("yaml-flow-leading-comment", ".yaml")
        file.text = '# example databaseChangeLog: []\ndatabaseChangeLog: []\n'
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        new YamlChangeLogSerializer().append(changeSet, file)
        def parsed = new org.yaml.snakeyaml.Yaml().load(file.text)

        then:
        parsed.databaseChangeLog.size() == 1
        parsed.databaseChangeLog[0].changeSet.id == "new"

        cleanup:
        file.delete()
    }

    def "flow style append ignores brackets in a trailing comment"() {
        given:
        def file = File.createTempFile("yaml-flow-comment", ".yaml")
        file.text = 'databaseChangeLog: [] # ]\n'
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        new YamlChangeLogSerializer().append(changeSet, file)
        def parsed = new org.yaml.snakeyaml.Yaml().load(file.text)

        then:
        parsed.databaseChangeLog.size() == 1
        parsed.databaseChangeLog[0].changeSet.id == "new"

        cleanup:
        file.delete()
    }

    def "flow style append preserves existing decimal scalar text"() {
        given:
        def file = File.createTempFile("yaml-flow-decimal", ".yaml")
        file.text = 'databaseChangeLog: [{changeSet: {id: existing, changes: [{update: {columns: [{column: {valueNumeric: 1234567890.123456789}}]}}]}}]'
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        new YamlChangeLogSerializer().append(changeSet, file)

        then:
        file.text.contains("1234567890.123456789")

        cleanup:
        file.delete()
    }

    def "append preserves existing decimal scalar text"() {
        given:
        def file = File.createTempFile("yaml-decimal", ".yaml")
        file.text = "databaseChangeLog:\n  - changeSet:\n      id: existing\n      changes:\n        - update:\n            columns:\n              - column:\n                  valueNumeric: 1234567890.123456789\n"
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        new YamlChangeLogSerializer().append(changeSet, file)

        then:
        file.text.contains("valueNumeric: 1234567890.123456789")

        cleanup:
        file.delete()
    }
    def "block append places the new changeset in the root list, not in nested changes"() {
        given:
        def file = File.createTempFile("yaml-nested-indent", ".yaml")
        file.text = '''databaseChangeLog:
  - changeSet:
      id: existing
      author: author
      changes:
        - createTable:
            tableName: t
'''
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        new YamlChangeLogSerializer().append(changeSet, file)
        def parsed = new org.yaml.snakeyaml.Yaml().load(file.text)

        then:
        parsed.databaseChangeLog.size() == 2
        parsed.databaseChangeLog[0].changeSet.id == "existing"
        parsed.databaseChangeLog[0].changeSet.changes.size() == 1
        parsed.databaseChangeLog[1].changeSet.id == "new"

        cleanup:
        file.delete()
    }

    def "append to a changelog without the databaseChangeLog key rebuilds a valid document"() {
        given:
        def file = File.createTempFile("yaml-no-key", ".yaml")
        file.text = fileText
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        new YamlChangeLogSerializer().append(changeSet, file)
        def parsed = new org.yaml.snakeyaml.Yaml().load(file.text)

        then:
        parsed.databaseChangeLog.size() == 1
        parsed.databaseChangeLog[0].changeSet.id == "new"

        cleanup:
        file.delete()

        where:
        fileText << ['# just a comment\n', 'metadata:\n  version: 1\n']
    }
    def "append after write keeps the document parseable with both changesets"() {
        given: "a changelog produced by write(), whose list items sit at column 0"
        def file = File.createTempFile("yaml-write-append", ".yaml")
        def serializer = new YamlChangeLogSerializer()
        def existing = new ChangeSet("existing", "author", false, false, null, null, null, null)
        file.withOutputStream { out ->
            serializer.write([existing], out)
        }

        when:
        serializer.append(new ChangeSet("new", "author", false, false, null, null, null, null), file)
        def parsed = new org.yaml.snakeyaml.Yaml().load(file.text)

        then:
        parsed.databaseChangeLog.size() == 2
        parsed.databaseChangeLog[0].changeSet.id == "existing"
        parsed.databaseChangeLog[1].changeSet.id == "new"

        cleanup:
        file.delete()
    }
}
