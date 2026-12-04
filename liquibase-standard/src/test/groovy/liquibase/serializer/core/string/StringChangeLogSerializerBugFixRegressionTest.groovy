package liquibase.serializer.core.string

import liquibase.change.ColumnConfig
import liquibase.change.core.CreateTableChange
import liquibase.changelog.ChangeSet
import spock.lang.Specification

class StringChangeLogSerializerBugFixRegressionTest extends Specification {

    def "collection serialization does not leave a trailing comma"() {
        given:
        def change = new CreateTableChange()
        change.setTableName("t")
        change.addColumn(new ColumnConfig(name: "id", type: "int"))
        def changeSet = new ChangeSet("1", "author", false, false, "path.xml", null, null, null)
        changeSet.addChange(change)

        when:
        def serialized = new StringChangeLogSerializer().serialize(changeSet, true)

        then:
        !(serialized =~ /,\s*(\]|\})/)
        !(serialized =~ /,\s*(\]|\})/)
    }
}
