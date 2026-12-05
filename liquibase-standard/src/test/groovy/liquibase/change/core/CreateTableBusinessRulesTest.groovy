package liquibase.change.core

import liquibase.change.ColumnConfig
import liquibase.change.ConstraintsConfig
import liquibase.database.core.H2Database
import liquibase.exception.UnexpectedLiquibaseException
import liquibase.sqlgenerator.SqlGeneratorFactory
import spock.lang.Specification

class CreateTableBusinessRulesTest extends Specification {

    def "create table preserves primary key, not null, unique and foreign key rules"() {
        given:
        def change = new CreateTableChange()
        change.tableName = "account"
        change.addColumn(new ColumnConfig()
                .setName("id")
                .setType("int")
                .setConstraints(new ConstraintsConfig().setPrimaryKey(true).setNullable(false)))
        change.addColumn(new ColumnConfig()
                .setName("email")
                .setType("varchar(200)")
                .setConstraints(new ConstraintsConfig().setNullable(false).setUnique(true).setUniqueConstraintName("uq_account_email")))
        def fk = new ConstraintsConfig()
        fk.setForeignKeyName("fk_account_owner")
        fk.setReferencedTableName("person")
        fk.setReferencedColumnNames("id")
        fk.setReferencedTableSchemaName("app")
        change.addColumn(new ColumnConfig()
                .setName("owner_id")
                .setType("int")
                .setConstraints(fk))

        when:
        def sql = SqlGeneratorFactory.getInstance()
                .generateSql(change.generateStatements(new H2Database()), new H2Database())
                .collect { it.toString().toUpperCase() }

        then:
        sql.first().contains("PRIMARY KEY")
        sql.first().contains("NOT NULL")
        sql.first().contains("UNIQUE")
        sql.first().contains("FOREIGN KEY")
        sql.first().contains("APP.PERSON")
        sql.first().contains("FK_ACCOUNT_OWNER")
    }

    def "foreign key references require a constraint name"() {
        given:
        def change = new CreateTableChange()
        change.tableName = "account"
        def fk = new ConstraintsConfig()
        fk.setReferencedTableName("person")
        fk.setReferencedColumnNames("id")
        change.addColumn(new ColumnConfig()
                .setName("owner_id")
                .setType("int")
                .setConstraints(fk))

        when:
        change.generateStatements(new H2Database())

        then:
        thrown(UnexpectedLiquibaseException)
    }

    def "table and column remarks are emitted for supporting databases"() {
        given:
        def change = new CreateTableChange()
        change.tableName = "account"
        change.remarks = "accounts"
        change.addColumn(new ColumnConfig().setName("id").setType("int").setRemarks("identifier"))

        when:
        def sql = SqlGeneratorFactory.getInstance()
                .generateSql(change.generateStatements(new H2Database()), new H2Database())
                .collect { it.toString().toUpperCase() }

        then:
        sql.any { it.contains("COMMENT ON TABLE ACCOUNT IS 'ACCOUNTS'") }
        sql.any { it.contains("COMMENT ON COLUMN ACCOUNT.ID IS 'IDENTIFIER'") }
    }
}
