package liquibase.datatype

import liquibase.database.Database
import liquibase.database.core.H2Database
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.MySQLDatabase
import liquibase.database.core.OracleDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.structure.core.DataType
import spock.lang.Specification
import spock.lang.Unroll

class DataTypeBusinessRequirementsTest extends Specification {

    private DataTypeFactory factory = DataTypeFactory.getInstance()

    @Unroll
    def "parses #description and resolves a database type for #database.shortName"() {
        when:
        def type = factory.fromDescription(description, database)
        def databaseType = type.toDatabaseDataType(database)

        then:
        type != null
        type.name != null
        databaseType != null
        databaseType.toString() != null
        !databaseType.toString().isEmpty()

        where:
        description      | database
        "varchar(50)"    | new H2Database()
        "int"            | new PostgresDatabase()
        "boolean"        | new MySQLDatabase()
        "datetime"       | new MSSQLDatabase()
        "decimal(10,2)"  | new OracleDatabase()
        "uuid"           | new PostgresDatabase()
        "json"           | new MySQLDatabase()
        "blob"           | new H2Database()
        "clob"           | new OracleDatabase()
    }

    @Unroll
    def "converts #value values to sql for #database.shortName"() {
        when:
        def type = factory.fromObject(value, database)
        def sql = type.objectToSql(value, database)

        then:
        sql != null
        !sql.isEmpty()

        where:
        value            | database
        "hello"          | new H2Database()
        42               | new PostgresDatabase()
        true             | new MySQLDatabase()
        new java.sql.Timestamp(0) | new MSSQLDatabase()
    }

    def "boolean literals follow database dialect"() {
        given:
        def h2 = new H2Database()
        def mysql = new MySQLDatabase()

        expect:
        factory.getTrueBooleanValue(h2) != null
        factory.getFalseBooleanValue(h2) != null
        factory.getTrueBooleanValue(mysql) != null
        factory.getFalseBooleanValue(mysql) != null
    }

    def "data type factory converts structure DataType descriptions"() {
        given:
        def dataType = new DataType("varchar")
        dataType.setColumnSize(20)

        when:
        def type = factory.from(dataType, new H2Database())

        then:
        type != null
        type.toDatabaseDataType(new H2Database()).toString().toUpperCase().contains("VARCHAR")
    }
}
