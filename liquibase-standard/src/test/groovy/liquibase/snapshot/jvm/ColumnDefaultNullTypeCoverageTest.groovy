package liquibase.snapshot.jvm

import liquibase.database.core.H2Database
import liquibase.database.core.OracleDatabase
import liquibase.snapshot.CachedRow
import liquibase.structure.core.Column
import liquibase.structure.core.Table
import liquibase.util.SqlUtil
import spock.lang.Specification

class ColumnDefaultNullTypeCoverageTest extends Specification {

    def "parse value returns strings unchanged without a type"() {
        expect:
        SqlUtil.parseValue(new H2Database(), "ABC", null) == "ABC"
        SqlUtil.parseValue(new H2Database(), 42, null) == 42
        SqlUtil.parseValue(new OracleDatabase(), "", null) == ""
    }

    def "parse value handles database functions and numeric types"() {
        when:
        def function = SqlUtil.parseValue(new H2Database(), "CURRENT_DATE", null)
        def number = SqlUtil.parseValue(new H2Database(), "42", new liquibase.structure.core.DataType("INT"))

        then:
        function == "CURRENT_DATE"
        number instanceof Number
    }

    def "oracle quoted literals on a type-less column stay strings"() {
        given:
        def column = new Column("c")
        column.setRelation(new Table("cat", "schema", "t"))
        def row = new CachedRow([DATA_DEFAULT: "'ABC'"])

        when:
        def value = new ColumnSnapshotGenerator().readDefaultValue(row, column, new OracleDatabase())

        then:
        value == "ABC"
    }

    def "oracle quoted literals and concatenations are distinguished"() {
        expect:
        SqlUtil.parseValue(new OracleDatabase(), "'O''Reilly'", null) == "O'Reilly"
        SqlUtil.parseValue(new OracleDatabase(), "42", null) == new java.math.BigDecimal("42")
        SqlUtil.parseValue(new OracleDatabase(), "'A'||'B'", null) instanceof liquibase.statement.DatabaseFunction
    }

    def "oracle defaults on a type-less column bypass type parsing"() {
        given:
        def column = new Column("c")
        column.setRelation(new Table("cat", "schema", "t"))
        def row = new CachedRow([DATA_DEFAULT: "ABC"])

        when:
        def value = new ColumnSnapshotGenerator().readDefaultValue(row, column, new OracleDatabase())

        then:
        value instanceof liquibase.statement.DatabaseFunction
    }
}
