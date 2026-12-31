package liquibase.change.core

import liquibase.change.AddColumnConfig
import spock.lang.Specification

class CreateIndexChangeBugFixRegressionTest extends Specification {

    def "addColumn works after columns were reset to null"() {
        given:
        def change = new CreateIndexChange()
        change.setColumns(null)
        def column = new AddColumnConfig(name: "id", type: "int")

        when:
        change.addColumn(column)

        then:
        change.columns == [column]
    }
}
