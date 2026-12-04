package liquibase.serializer.core.string

import liquibase.change.ColumnConfig
import liquibase.change.core.CreateTableChange
import liquibase.changelog.ChangeSet
import spock.lang.Specification

class StringSerializerCoverageTest extends Specification {

    private ChangeSet changeSet() {
        def change = new CreateTableChange()
        change.setTableName("t")
        change.addColumn(new ColumnConfig(name: "id", type: "int"))
        def changeSet = new ChangeSet("1", "author", false, false, "path.xml", null, null, null)
        changeSet.addChange(change)
        return changeSet
    }

    def "serializer exposes txt extension and default priority"() {
        given:
        def serializer = new StringChangeLogSerializer()

        expect:
        serializer.validFileExtensions == ["txt"] as String[]
        serializer.priority == liquibase.serializer.LiquibaseSerializer.PRIORITY_DEFAULT
    }

    def "write and append are no-ops for the string serializer"() {
        given:
        def serializer = new StringChangeLogSerializer()
        def out = new ByteArrayOutputStream()

        when:
        serializer.write([changeSet()], out)
        serializer.append(changeSet(), File.createTempFile("string-ser", ".txt"))

        then:
        out.size() == 0
    }

    def "serialize renders nested changesets with stable text"() {
        when:
        def out = new StringChangeLogSerializer().serialize(changeSet(), true)

        then:
        out.startsWith("changeSet:")
        out.contains("tableName=\"t\"")
        !(out =~ /,\s*(\]|\})/)
    }

    def "field filter can exclude fields"() {
        given:
        def filter = new StringChangeLogSerializer.FieldFilter() {
            @Override
            boolean include(Object obj, String field, Object value) {
                return field != "author"
            }
        }
        def serializer = new StringChangeLogSerializer(filter)

        when:
        def out = serializer.serialize(changeSet(), true)

        then:
        !out.contains("author=")
    }

    def "field filter includes fields by default"() {
        expect:
        new StringChangeLogSerializer.FieldFilter().include(null, "any", "value")
    }
}
