package liquibase.sqlgenerator.core

import liquibase.database.core.MSSQLDatabase
import liquibase.statement.core.SetTableRemarksStatement
import spock.lang.Specification
import spock.lang.Unroll

class SetTableRemarksGeneratorTest extends Specification {

    @Unroll
    def "mssql escapes schema [#schemaName] and table [#tableName] inside string literals"() {
        when:
        def statement = new SetTableRemarksStatement(null, schemaName, tableName, "it's a remark")
        def sql = new SetTableRemarksGenerator().generateSql(statement, new MSSQLDatabase(), null)

        then:
        sql.length == 1
        sql[0].toSql() == expectedSql(expectedSchema, expectedTable)

        where:
        schemaName | tableName  | expectedSchema | expectedTable
        "dbo"      | "person"   | "dbo"          | "person"
        null       | "person"   | "dbo"          | "person"
        "dbo"      | "per]son"  | "dbo"          | "per]son"
        "dbo"      | "a'b"      | "dbo"          | "a''b"
        "s'ch"     | "person"   | "s''ch"        | "person"
        "s'ch"     | "a');--'"  | "s''ch"        | "a'');--''"
    }

    private static String expectedSql(String schema, String table) {
        return "IF EXISTS( " +
                " SELECT extended_properties.value" +
                " FROM sys.extended_properties" +
                " WHERE major_id = OBJECT_ID('" + schema + "." + table + "')" +
                " AND name = N'MS_DESCRIPTION'" +
                " AND minor_id = 0" +
                " )" +
                " BEGIN " +
                " EXEC sys.sp_updateextendedproperty @name = N'MS_Description'" +
                " , @value = N'it''s a remark'" +
                " , @level0type = N'SCHEMA'" +
                " , @level0name = N'" + schema + "'" +
                " , @level1type = N'TABLE'" +
                " , @level1name = N'" + table + "'" +
                " END " +
                " ELSE " +
                " BEGIN " +
                " EXEC sys.sp_addextendedproperty @name = N'MS_Description'" +
                " , @value = N'it''s a remark'" +
                " , @level0type = N'SCHEMA'" +
                " , @level0name = N'" + schema + "'" +
                " , @level1type = N'TABLE'" +
                " , @level1name = N'" + table + "'" +
                " END"
    }
}
