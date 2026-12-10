package liquibase.serializer.core.json

import liquibase.change.AddColumnConfig
import liquibase.change.core.AddColumnChange
import liquibase.changelog.ChangeSet
import spock.lang.Specification

import java.nio.file.Files
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions

class JsonChangeLogSerializerEdgeBugFixRegressionTest extends Specification {

    def "numeric values and control characters remain valid json"() {
        given:
        def file = File.createTempFile("json-edge", ".json")
        file.text = '{"databaseChangeLog":[{"changeSet":{"id":"existing","author":"author"}}]}'
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)
        changeSet.setComments("page\fform")
        def column = new AddColumnConfig()
        column.setName("n")
        column.setValueNumeric("01")
        def change = new AddColumnChange()
        change.addColumn(column)
        changeSet.addChange(change)

        when:
        new JsonChangeLogSerializer().append(changeSet, file)
        def parsed = StrictJsonParser.parse(file.text)

        then:
        file.text.contains('"valueNumeric":1')
        file.text.contains('\\f')
        !file.text.contains('\u000c')
        parsed.databaseChangeLog.size() == 2
        parsed.databaseChangeLog[1].changeSet.comment == "page\u000cform"
        parsed.databaseChangeLog[1].changeSet.changes[0].addColumn.columns[0].column.valueNumeric == 1

        cleanup:
        file.delete()
    }

    def "append preserves additional root properties and unicode separators"() {
        given:
        def file = File.createTempFile("json-root", ".json")
        file.text = '{"$schema":"changelog.schema.json","databaseChangeLog":[]}'
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)
        changeSet.setComments("a\u2028b")

        when:
        new JsonChangeLogSerializer().append(changeSet, file)

        then:
        file.text.contains('"$schema":"changelog.schema.json"')

        cleanup:
        file.delete()
    }

    def "append follows a symbolic link target"() {
        given:
        def target = File.createTempFile("json-link-target", ".json")
        target.text = '{"databaseChangeLog":[]}'
        def link = new File(target.parentFile, target.getName() + "-link.json")
        java.nio.file.Files.createSymbolicLink(link.toPath(), target.toPath())

        when:
        new JsonChangeLogSerializer().append(
                new ChangeSet("new", "author", false, false, null, null, null, null), link)

        then:
        target.text.contains('"new"')

        cleanup:
        link.delete()
        target.delete()
    }

    def "non-finite numeric append fails without changing the file"() {
        given:
        def file = File.createTempFile("json-nonfinite", ".json")
        def original = '{"databaseChangeLog":[]}'
        file.text = original
        def column = new AddColumnConfig()
        column.setName("n")
        column.setValueNumeric(Double.NaN)
        def change = new AddColumnChange()
        change.addColumn(column)
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)
        changeSet.addChange(change)

        when:
        new JsonChangeLogSerializer().append(changeSet, file)

        then:
        thrown(IllegalArgumentException)
        file.text == original

        cleanup:
        file.delete()
    }

    def "append targets only the root databaseChangeLog array"() {
        given:
        def file = File.createTempFile("json-root-nested", ".json")
        file.text = '{"metadata":{"databaseChangeLog":[]},"databaseChangeLog":[{"changeSet":{"id":"old","author":"author"}}],"other":[]}'
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        new JsonChangeLogSerializer().append(changeSet, file)
        def parsed = StrictJsonParser.parse(file.text)

        then:
        parsed.databaseChangeLog.size() == 2
        parsed.databaseChangeLog[1].changeSet.id == "new"
        parsed.metadata.databaseChangeLog == []
        parsed.other == []

        cleanup:
        file.delete()
    }

    def "append preserves existing decimal scalar text"() {
        given:
        def file = File.createTempFile("json-decimal", ".json")
        file.text = '{"databaseChangeLog":[{"changeSet":{"id":"existing","changes":{"valueNumeric":1234567890.123456789}}}]}'
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        new JsonChangeLogSerializer().append(changeSet, file)

        then:
        file.text.contains('1234567890.123456789')

        cleanup:
        file.delete()
    }

    def "append preserves restrictive posix permissions"() {
        given:
        def file = File.createTempFile("json-perm", ".json")
        file.text = '{"databaseChangeLog":[]}'
        def view = Files.getFileStore(file.toPath()).supportsFileAttributeView(PosixFileAttributeView)
        if (view) {
            Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("rw-------"))
        }

        when:
        new JsonChangeLogSerializer().append(
                new ChangeSet("new", "author", false, false, null, null, null, null), file)

        then:
        !view || Files.getPosixFilePermissions(file.toPath()) == PosixFilePermissions.fromString("rw-------")

        cleanup:
        file.delete()
    }
    def "strict parser rejects malformed numbers and unicode escapes"() {
        expect: "valid forms still parse"
        StrictJsonParser.parse('{"a": 1.5}').a == 1.5
        StrictJsonParser.parse('{"a": -12e3}').a == new BigDecimal("-12e3")
        StrictJsonParser.parse('{"a": "\\u0041"}').a == "A"

        when: "a number with a trailing dot"
        StrictJsonParser.parse('{"a": 1.}')
        then:
        thrown(IllegalArgumentException)

        when: "a number with a leading zero"
        StrictJsonParser.parse('{"a": 01}')
        then:
        thrown(IllegalArgumentException)

        when: "a number with a leading sign"
        StrictJsonParser.parse('{"a": +1}')
        then:
        thrown(IllegalArgumentException)

        when: "a unicode escape with a non-hex digit"
        StrictJsonParser.parse('{"a": "\\u+041"}')
        then:
        thrown(IllegalArgumentException)
    }
}
