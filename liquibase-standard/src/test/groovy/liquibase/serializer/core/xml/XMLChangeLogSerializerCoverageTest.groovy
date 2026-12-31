package liquibase.serializer.core.xml

import liquibase.change.ColumnConfig
import liquibase.change.ConstraintsConfig
import liquibase.change.core.CreateTableChange
import liquibase.changelog.ChangeSet
import liquibase.exception.UnexpectedLiquibaseException
import liquibase.statement.SequenceCurrentValueFunction
import liquibase.statement.SequenceNextValueFunction
import spock.lang.Specification

class XMLChangeLogSerializerCoverageTest extends Specification {

    private ChangeSet changeSet() {
        def change = new CreateTableChange()
        change.setTableName("t")
        change.addColumn(new ColumnConfig(name: "id", type: "int"))
        def changeSet = new ChangeSet("1", "author", false, false, null, null, null, null)
        changeSet.addChange(change)
        return changeSet
    }

    def "serialize and write produce changelog xml"() {
        given:
        def serializer = new XMLChangeLogSerializer()
        def out = new ByteArrayOutputStream()

        when:
        def serialized = serializer.serialize(changeSet(), true)
        serializer.write([changeSet()], out)

        then:
        serialized.contains("<changeSet")
        serialized.contains("<createTable")
        out.toString("UTF-8").contains("<databaseChangeLog")
        out.toString("UTF-8").contains("createTable")
    }

    def "append creates a new changelog when the existing file has no closing tag"() {
        given:
        def file = File.createTempFile("xml-append", ".xml")
        file.text = "existing"

        when:
        new XMLChangeLogSerializer().append(changeSet(), file)

        then:
        file.text.contains("<databaseChangeLog")

        cleanup:
        file.delete()
    }

    def "append inserts before an existing closing tag"() {
        given:
        def file = File.createTempFile("xml-append-existing", ".xml")
        file.text = "<?xml version=\"1.1\"?><databaseChangeLog></databaseChangeLog>"

        when:
        new XMLChangeLogSerializer().append(changeSet(), file)

        then:
        file.text.contains("<changeSet")
        file.text.contains("</databaseChangeLog>")

        cleanup:
        file.delete()
    }

    def "column node covers sequence and constraint attributes"() {
        given:
        def column = new ColumnConfig(name: "id", type: "int")
        column.setValueSequenceCurrent(new SequenceCurrentValueFunction("seq"))
        column.setValueSequenceNext(new SequenceNextValueFunction("seq"))
        column.setDefaultValueBoolean(true)
        column.setConstraints(new ConstraintsConfig().setNullable(false).setPrimaryKey(true))

        when:
        def node = new XMLChangeLogSerializer().createNode(column)

        then:
        node.getAttribute("valueSequenceCurrent") == "seq"
        node.getAttribute("valueSequenceNext") == "seq"
        node.getAttribute("defaultValueBoolean") == "true"
        node.getElementsByTagName("constraints").length == 1
    }

    def "invalid xml characters are rejected"() {
        when:
        new XMLChangeLogSerializer().checkString("bad\u0001value")

        then:
        def error = thrown(UnexpectedLiquibaseException)
        error.message.startsWith(XMLChangeLogSerializer.INVALID_STRING_ENCODING_MESSAGE)
    }

    def "file extension metadata is stable"() {
        expect:
        new XMLChangeLogSerializer().validFileExtensions == ["xml"] as String[]
        new XMLChangeLogSerializer().priority == liquibase.serializer.LiquibaseSerializer.PRIORITY_DEFAULT
    }
}
