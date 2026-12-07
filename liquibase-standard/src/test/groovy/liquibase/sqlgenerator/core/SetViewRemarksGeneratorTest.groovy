package liquibase.sqlgenerator.core

import liquibase.database.core.MSSQLDatabase
import liquibase.statement.core.SetViewRemarksStatement
import spock.lang.Specification
import spock.lang.Unroll

class SetViewRemarksGeneratorTest extends Specification {

    @Unroll
    def "mssql escapes schema [#schemaName] and view [#viewName] inside string literals"() {
        when:
        def statement = new SetViewRemarksStatement(null, schemaName, viewName, "it's a remark")
        def sql = new SetViewRemarksGenerator().generateSql(statement, new MSSQLDatabase(), null)

        then:
        sql.length == 1
        sql[0].toSql() == expectedSql(expectedSchema, expectedView)

        where:
        schemaName | viewName     | expectedSchema | expectedView
        "dbo"      | "person_v"   | "dbo"          | "person_v"
        null       | "person_v"   | "dbo"          | "person_v"
        "dbo"      | "per]son_v"  | "dbo"          | "per]son_v"
        "dbo"      | "a'b"        | "dbo"          | "a''b"
        "s'ch"     | "person_v"   | "s''ch"        | "person_v"
        "s'ch"     | "a');--'"    | "s''ch"        | "a'');--''"
    }

    private static String expectedSql(String schema, String view) {
        return "IF EXISTS( " +
                " SELECT extended_properties.value" +
                " FROM sys.extended_properties" +
                " WHERE major_id = OBJECT_ID('" + schema + "." + view + "')" +
                " AND name = N'MS_DESCRIPTION'" +
                " AND minor_id = 0" +
                " )" +
                " BEGIN " +
                " EXEC sys.sp_updateextendedproperty @name = N'MS_Description'" +
                " , @value = N'it''s a remark'" +
                " , @level0type = N'SCHEMA'" +
                " , @level0name = N'" + schema + "'" +
                " , @level1type = N'VIEW'" +
                " , @level1name = N'" + view + "'" +
                " END " +
                " ELSE " +
                " BEGIN " +
                " EXEC sys.sp_addextendedproperty @name = N'MS_Description'" +
                " , @value = N'it''s a remark'" +
                " , @level0type = N'SCHEMA'" +
                " , @level0name = N'" + schema + "'" +
                " , @level1type = N'VIEW'" +
                " , @level1name = N'" + view + "'" +
                " END"
    }
}
