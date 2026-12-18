package liquibase.change

import liquibase.change.core.AddColumnChange
import liquibase.change.core.CreateTableChange
import liquibase.database.core.H2Database
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Table
import spock.lang.Specification

class ChangeMetadataBusinessRequirementsTest extends Specification {

    def "change factory exposes registered changes and creates them by name"() {
        when:
        def created = ChangeFactory.getInstance().create("createTable")
        def addColumn = ChangeFactory.getInstance().create("addColumn")
        def defined = ChangeFactory.getInstance().getDefinedChanges()

        then:
        created instanceof CreateTableChange
        addColumn instanceof AddColumnChange
        defined.contains("createTable")
        defined.contains("addColumn")
    }

    def "change metadata exposes required parameters for a createTable change"() {
        when:
        def metadata = ChangeFactory.getInstance().getChangeMetaData(new CreateTableChange())
        def required = metadata.getRequiredParameters(new H2Database())
        def optional = metadata.getOptionalParameters(new H2Database())

        then:
        metadata.name == "createTable"
        required.containsKey("tableName")
        optional.containsKey("remarks")
    }

    def "change validation reports a missing table name"() {
        when:
        def errors = new CreateTableChange().validate(new H2Database())

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.contains("tableName") }
    }

    def "column config copies snapshot metadata and typed values"() {
        given:
        def snapshot = new Column(Table.class, null, "PUBLIC", "ACCOUNT", "created_at")
        snapshot.setType(new DataType("timestamp"))
        snapshot.setNullable(false)
        snapshot.setDefaultValue("CURRENT_TIMESTAMP")
        snapshot.setRemarks("creation time")
        def config = new ColumnConfig(snapshot)

        expect:
        config.name == "created_at"
        config.type == "timestamp"
        config.constraints?.isNullable() == false
        config.defaultValue == "CURRENT_TIMESTAMP"
        config.remarks == "creation time"

        when:
        config.setValueNumeric(42)
        config.setValueBoolean(true)

        then:
        config.valueNumeric == 42
        config.valueBoolean == true
    }
}
