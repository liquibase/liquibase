package liquibase.sqlgenerator.core

import liquibase.database.core.MSSQLDatabase
import liquibase.statement.core.SetColumnRemarksStatement
import liquibase.util.ColumnParentType
import spock.lang.Specification
import spock.lang.Unroll

class SetColumnRemarksGeneratorTest extends Specification {

    @Unroll
    def "mssql escapes schema [#schemaName], table [#tableName] and column [#columnName] inside string literals"() {
        when:
        def statement = new SetColumnRemarksStatement(null, schemaName, tableName, columnName, "it's a remark", null, parentType.name())
        def sql = new SetColumnRemarksGenerator().generateSql(statement, new MSSQLDatabase(), null)

        then:
        sql.length == 1
        sql[0].toSql() == expectedSql(expectedSchema, expectedTable, expectedColumn, parentType.name())

        where:
        schemaName | tableName | columnName | parentType             | expectedSchema | expectedTable | expectedColumn
        "dbo"      | "person"  | "name"     | ColumnParentType.TABLE | "dbo"          | "person"      | "name"
        null       | "person"  | "name"     | ColumnParentType.TABLE | "dbo"          | "person"      | "name"
        "dbo"      | "person"  | "name"     | ColumnParentType.VIEW  | "dbo"          | "person"      | "name"
        "dbo"      | "per]son" | "na]me"    | ColumnParentType.TABLE | "dbo"          | "per]son"     | "na]me"
        "dbo"      | "person"  | "a'b"      | ColumnParentType.TABLE | "dbo"          | "person"      | "a''b"
        "dbo"      | "a'b"     | "name"     | ColumnParentType.TABLE | "dbo"          | "a''b"        | "name"
        "s'ch"     | "person"  | "name"     | ColumnParentType.VIEW  | "s''ch"        | "person"      | "name"
        "s'ch"     | "a');--'" | "c' OR 1=1" | ColumnParentType.TABLE | "s''ch"       | "a'');--''"   | "c'' OR 1=1"
    }

    private static String expectedSql(String schema, String table, String column, String targetObject) {
        return "IF EXISTS( " +
                " SELECT extended_properties.value" +
                " FROM sys.extended_properties" +
                " WHERE major_id = OBJECT_ID('" + schema + "." + table + "')" +
                " AND name = N'MS_DESCRIPTION'" +
                " AND minor_id = (" +
                " SELECT column_id" +
                " FROM sys.columns" +
                " WHERE name = '" + column + "'" +
                " AND object_id = OBJECT_ID('" + schema + "." + table + "'))" +
                " )" +
                " BEGIN " +
                " EXEC sys.sp_updateextendedproperty @name = N'MS_Description'" +
                " , @value = N'it''s a remark'" +
                " , @level0type = N'SCHEMA'" +
                " , @level0name = N'" + schema + "'" +
                " , @level1type = N'" + targetObject + "'" +
                " , @level1name = N'" + table + "'" +
                " , @level2type = N'COLUMN'" +
                " , @level2name = N'" + column + "'" +
                " END " +
                " ELSE " +
                " BEGIN " +
                " EXEC sys.sp_addextendedproperty @name = N'MS_Description'" +
                " , @value = N'it''s a remark'" +
                " , @level0type = N'SCHEMA'" +
                " , @level0name = N'" + schema + "'" +
                " , @level1type = N'" + targetObject + "'" +
                " , @level1name = N'" + table + "'" +
                " , @level2type = N'COLUMN'" +
                " , @level2name = N'" + column + "'" +
                " END"
    }
}
