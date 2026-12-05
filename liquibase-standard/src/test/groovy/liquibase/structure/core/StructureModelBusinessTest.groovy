package liquibase.structure.core

import liquibase.structure.DatabaseObject
import spock.lang.Specification

class StructureModelBusinessTest extends Specification {

    def "column constructor attaches the requested table relation and schema"() {
        when:
        def column = new Column(Table.class, "cat", "app", "account", "status")

        then:
        column.name == "status"
        column.relation instanceof Table
        ((Table) column.relation).name == "account"
        column.relation.schema.name == "app"
        column.relation.schema.catalogName == "cat"
        column.containingObjects.contains(column.relation)
    }

    def "view-backed column keeps a view relation"() {
        when:
        def column = new Column(View.class, null, "app", "active_accounts", "status")

        then:
        column.relation instanceof View
        ((View) column.relation).name == "active_accounts"
    }

    def "table columns are addressable by name and preserve relation"() {
        given:
        def table = new Table(null, "app", "account")

        when:
        table.addColumn(new Column("id"))
        table.addColumn(new Column("status"))

        then:
        table.getColumn("status").name == "status"
        table.getColumn("STATUS") == table.getColumn("status")
        table.getColumns()*.name == ["id", "status"]
    }

    def "foreign key records both base and referenced columns"() {
        given:
        def base = new Column("owner_id")
        def referenced = new Column("id")

        when:
        def foreignKey = new ForeignKey("fk_account_owner", null, "app", "account", base)
                .setPrimaryKeyTable(new Table(null, "app", "person"))
                .addPrimaryKeyColumn(referenced)

        then:
        foreignKey.foreignKeyColumns*.name == ["owner_id"]
        foreignKey.primaryKeyColumns*.name == ["id"]
        foreignKey.containingObjects*.name as Set == ["owner_id", "id"] as Set
    }

    def "unique constraint exposes its columns and containing relation"() {
        given:
        def table = new Table(null, "app", "account")

        when:
        def constraint = new UniqueConstraint("uq_email", null, "app", "account",
                new Column("email"), new Column("tenant_id"))

        then:
        constraint.columns*.name == ["email", "tenant_id"]
        constraint.containingObjects*.name as Set == ["email", "tenant_id"] as Set
    }

    def "sequence retains schema and name identity"() {
        when:
        def sequence = new Sequence(null, "app", "account_seq")

        then:
        sequence.name == "account_seq"
        sequence.schema.name == "app"
        sequence.containingObjects == null
    }
}
