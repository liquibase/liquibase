package liquibase.sqlgenerator.core

import liquibase.database.core.SQLiteDatabase
import liquibase.datatype.DataTypeFactory
import liquibase.statement.UniqueConstraint
import liquibase.statement.core.CreateTableStatement
import spock.lang.Specification

class CreateTableGeneratorBugFixRegressionTest extends Specification {

    def "repeated generation does not duplicate merged unique constraint columns"() {
        given:
        def database = new SQLiteDatabase()
        database.setOutputDefaultSchema(true)
        def type = DataTypeFactory.getInstance().fromDescription("INTEGER", database)
        def statement = new CreateTableStatement("CATALOG_NAME", "SCHEMA_NAME", "TABLE_NAME")
        statement.addColumn("MY_KEY", type, new UniqueConstraint("SAME"))
        statement.addColumn("MY_OTHER_KEY", type, new UniqueConstraint("SAME"))
        def generator = new CreateTableGenerator()

        when:
        def first = generator.generateSql(statement, database, null)[0].toSql()
        def second = generator.generateSql(statement, database, null)[0].toSql()

        then:
        first == second
        second.contains("UNIQUE (MY_KEY, MY_OTHER_KEY)")
        !second.contains("MY_KEY, MY_OTHER_KEY, MY_KEY")
    }
}
