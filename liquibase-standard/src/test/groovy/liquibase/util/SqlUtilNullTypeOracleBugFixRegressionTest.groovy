package liquibase.util

import liquibase.database.core.OracleDatabase
import liquibase.statement.DatabaseFunction
import spock.lang.Specification

class SqlUtilNullTypeOracleBugFixRegressionTest extends Specification {

    def "unquoted oracle expressions stay database functions without a type"() {
        expect:
        SqlUtil.parseValue(new OracleDatabase(), "SYSDATE", null) instanceof DatabaseFunction
        SqlUtil.parseValue(new OracleDatabase(), "'literal'", null) == "literal"
        SqlUtil.parseValue(new OracleDatabase(), "'O''Reilly'", null) == "O'Reilly"
        SqlUtil.parseValue(new OracleDatabase(), "'A'||'B'", null) instanceof DatabaseFunction
        SqlUtil.parseValue(new OracleDatabase(), "42", null) == new BigDecimal("42")
        SqlUtil.parseValue(new OracleDatabase(), "", null) == ""
    }
}
