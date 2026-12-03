package liquibase.serializer.core.json

import liquibase.change.AddColumnConfig
import liquibase.change.core.AddColumnChange
import liquibase.changelog.ChangeSet
import org.yaml.snakeyaml.Yaml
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
        def parsed = new Yaml().load(file.text)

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
}
