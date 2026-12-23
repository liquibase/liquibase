package liquibase.change

import liquibase.change.core.AddDefaultValueChange
import liquibase.change.core.CreateSequenceChange
import liquibase.change.core.CreateViewChange
import liquibase.change.core.DropTableChange
import liquibase.change.core.ModifyDataTypeChange
import liquibase.change.core.RenameTableChange
import liquibase.database.core.H2Database
import spock.lang.Specification
import spock.lang.Unroll

class ChangeValidationBusinessRequirementsTest extends Specification {

    private H2Database database = new H2Database()

    @Unroll
    def "#name rejects a missing required field"() {
        given:
        def change = createChange(name)

        when:
        def errors = change.validate(database)

        then:
        errors.hasErrors()
        errors.errorMessages.any { it.toLowerCase().contains(field.toLowerCase()) }

        where:
        name             | field
        "dropTable"      | "tableName"
        "renameTable"    | "oldTableName"
        "createSequence" | "sequenceName"
        "modifyDataType" | "tableName"
        "createView"     | "viewName"
        "addDefaultValue"| "tableName"
    }

    @Unroll
    def "#name accepts a fully populated change"() {
        given:
        def change = createChange(name)
        populate(change, name)

        when:
        def errors = change.validate(database)

        then:
        !errors.hasErrors()

        where:
        name << ["dropTable", "renameTable", "createSequence", "modifyDataType", "createView", "addDefaultValue"]
    }

    private Change createChange(String name) {
        return ChangeFactory.getInstance().create(name)
    }

    private void populate(Change change, String name) {
        switch (name) {
            case "dropTable":
                ((DropTableChange) change).setTableName("ACCOUNT")
                break
            case "renameTable":
                ((RenameTableChange) change).setOldTableName("ACCOUNT")
                ((RenameTableChange) change).setNewTableName("ACCOUNT_NEW")
                break
            case "createSequence":
                ((CreateSequenceChange) change).setSequenceName("ACCOUNT_SEQ")
                break
            case "modifyDataType":
                ((ModifyDataTypeChange) change).setTableName("ACCOUNT")
                ((ModifyDataTypeChange) change).setColumnName("name")
                ((ModifyDataTypeChange) change).setNewDataType("varchar(100)")
                break
            case "createView":
                ((CreateViewChange) change).setViewName("ACTIVE_ACCOUNT")
                ((CreateViewChange) change).setSelectQuery("SELECT id FROM ACCOUNT")
                break
            case "addDefaultValue":
                ((AddDefaultValueChange) change).setTableName("ACCOUNT")
                ((AddDefaultValueChange) change).setColumnName("name")
                ((AddDefaultValueChange) change).setDefaultValue("unknown")
                break
        }
    }
}
