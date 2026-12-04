package liquibase.serializer.core.xml

import liquibase.change.ColumnConfig
import liquibase.statement.SequenceCurrentValueFunction
import spock.lang.Specification

class XMLChangeLogSerializerBugFixRegressionTest extends Specification {

    def "column valueSequenceCurrent is written with the correct attribute name"() {
        given:
        def column = new ColumnConfig(name: "id", type: "int")
        column.setValueSequenceCurrent(new SequenceCurrentValueFunction("seq"))

        when:
        def node = new XMLChangeLogSerializer().createNode(column)

        then:
        node.getAttribute("valueSequenceCurrent") == "seq"
        node.getAttribute("valueSequenceNext") == ""
    }
}
