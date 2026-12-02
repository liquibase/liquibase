package liquibase.serializer.core.json

import liquibase.change.core.CreateTableChange
import liquibase.changelog.ChangeSet
import org.yaml.snakeyaml.Yaml
import spock.lang.Specification

class JsonSerializerCoverageTest extends Specification {

    private ChangeSet changeSet(int id) {
        def changeSet = new ChangeSet(id.toString(), "author", false, false, "path.json", null, null, null)
        def change = new CreateTableChange()
        change.setTableName("t" + id)
        changeSet.addChange(change)
        return changeSet
    }

    def "write emits a parseable json changelog with multiple changesets"() {
        given:
        def out = new ByteArrayOutputStream()

        when:
        new JsonChangeLogSerializer().write([changeSet(1), changeSet(2)], out)

        then:
        def parsed = new Yaml().load(out.toString())
        parsed.databaseChangeLog.size() == 2
        out.toString().contains('"databaseChangeLog"')
    }

    def "write handles an empty child list"() {
        given:
        def out = new ByteArrayOutputStream()

        when:
        new JsonChangeLogSerializer().write([], out)

        then:
        def parsed = new Yaml().load(out.toString())
        parsed.databaseChangeLog == []
    }

    def "json serializers expose the json extension"() {
        expect:
        new JsonChangeLogSerializer().validFileExtensions == ["json"] as String[]
        new JsonSnapshotSerializer().validFileExtensions == ["json"] as String[]
    }
}
