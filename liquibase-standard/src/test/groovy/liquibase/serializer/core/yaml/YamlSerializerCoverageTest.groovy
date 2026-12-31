package liquibase.serializer.core.yaml

import liquibase.change.core.CreateTableChange
import liquibase.changelog.ChangeSet
import spock.lang.Specification

class YamlSerializerCoverageTest extends Specification {

    private ChangeSet changeSet() {
        def change = new CreateTableChange()
        change.setTableName("t")
        change.addColumn(new liquibase.change.ColumnConfig(name: "id", type: "int"))
        def changeSet = new ChangeSet("1", "author", false, false, null, null, null, null)
        changeSet.addChange(change)
        return changeSet
    }

    def "serialize emits a changeset yaml document"() {
        when:
        def out = new YamlChangeLogSerializer().serialize(changeSet(), true)

        then:
        out.contains("changeSet")
        out.contains("createTable")
        out.contains("author: author")
    }

    def "write emits a databaseChangeLog containing the changesets"() {
        given:
        def out = new ByteArrayOutputStream()

        when:
        new YamlChangeLogSerializer().write([changeSet()], out)

        then:
        out.toString("UTF-8").contains("databaseChangeLog")
        out.toString("UTF-8").contains("createTable")
    }

    def "valid extensions and priority are stable"() {
        given:
        def serializer = new YamlChangeLogSerializer()

        expect:
        serializer.validFileExtensions == ["yaml", "yml"] as String[]
        serializer.priority == liquibase.serializer.LiquibaseSerializer.PRIORITY_DEFAULT
    }

    def "empty collections are omitted from the serialized map"() {
        given:
        def changeSet = new ChangeSet("1", "author", false, false, null, null, null, null)
        changeSet.setComments("")

        when:
        def yaml = new YamlChangeLogSerializer().serialize(changeSet, true)

        then:
        !yaml.contains("comments: ''")
    }
}
