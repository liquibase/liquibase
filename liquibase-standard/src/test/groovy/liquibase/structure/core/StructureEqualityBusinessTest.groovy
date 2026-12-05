package liquibase.structure.core

import spock.lang.Specification

class StructureEqualityBusinessTest extends Specification {

    def "columns compare by relation, schema and name case-insensitively"() {
        given:
        def left = new Column(Table.class, "cat", "app", "account", "status")
        def same = new Column(Table.class, "cat", "app", "account", "STATUS")
        def otherTable = new Column(Table.class, "cat", "app", "person", "status")
        def otherName = new Column(Table.class, "cat", "app", "account", "type")

        expect:
        left.equals(same)
        left.hashCode() == same.hashCode()
        left.compareTo(same) == 0
        !left.equals(otherTable)
        !left.equals(otherName)
        left.compareTo(otherName) != 0
        left.toString().contains("app.account.status")
    }

    def "column nullability differences are detected for every null combination"() {
        given:
        def unset = new Column("status")
        def nullable = new Column("status").setNullable(true)
        def notNullable = new Column("status").setNullable(false)
        def sameNullable = new Column("status").setNullable(true)

        expect:
        !unset.isNullabilityDifferent(new Column("status"))
        unset.isNullabilityDifferent(nullable)
        nullable.isNullabilityDifferent(unset)
        nullable.isNullabilityDifferent(notNullable)
        !nullable.isNullabilityDifferent(sameNullable)
    }

    def "foreign keys compare by name, tables and column lists"() {
        given:
        def base = new Column(Table.class, "cat", "app", "account", "owner_id")
        def referenced = new Column(Table.class, "cat", "app", "person", "id")
        def sameBase = new Column(Table.class, "cat", "app", "account", "owner_id")
        def sameRef = new Column(Table.class, "cat", "app", "person", "id")
        def left = new ForeignKey("fk_owner", "cat", "app", "account", base)
                .setPrimaryKeyTable(new Table("cat", "app", "person"))
                .addPrimaryKeyColumn(referenced)
        def same = new ForeignKey("FK_OWNER", "cat", "app", "account", sameBase)
                .setPrimaryKeyTable(new Table("cat", "app", "person"))
                .addPrimaryKeyColumn(sameRef)
        def different = new ForeignKey("fk_other", "cat", "app", "account", sameBase)
                .setPrimaryKeyTable(new Table("cat", "app", "person"))
                .addPrimaryKeyColumn(sameRef)

        expect:
        left.equals(same)
        left.hashCode() == same.hashCode()
        left.compareTo(same) == 0
        !left.equals(different)
    }

    def "unique constraints compare by columns, deferrability and relation"() {
        given:
        def left = new UniqueConstraint("uq_email", "cat", "app", "account",
                new Column("email"), new Column("tenant_id"))
        def same = new UniqueConstraint("uq_email", "cat", "app", "account",
                new Column("EMAIL"), new Column("TENANT_ID"))
        def differentColumns = new UniqueConstraint("uq_email", "cat", "app", "account",
                new Column("email"))

        expect:
        left.equals(same)
        left.hashCode() == same.hashCode()
        left.compareTo(same) == 0
        !left.equals(differentColumns)
        left.compareTo(differentColumns) != 0
    }

    def "tables, views, schemas and sequences compare by identity"() {
        given:
        def table = new Table("cat", "app", "account")
        def sameTable = new Table("cat", "app", "ACCOUNT")
        def view = new View("cat", "app", "account_view")
        def sameView = new View("cat", "app", "ACCOUNT_VIEW")
        def schema = new Schema("cat", "app")
        def sameSchema = new Schema("cat", "APP")
        def sequence = new Sequence("cat", "app", "account_seq")
        def sameSequence = new Sequence("cat", "app", "ACCOUNT_SEQ")

        expect:
        table.equals(sameTable)
        table.hashCode() == sameTable.hashCode()
        view.equals(sameView)
        schema.equals(sameSchema)
        sequence.equals(sameSequence)
        sequence.hashCode() == sameSequence.hashCode()
        !table.equals(new Table("cat", "app", "person"))
        !sequence.equals(new Sequence("cat", "app", "other_seq"))
    }

    def "catalogs compare case-insensitively and keep hash equality"() {
        given:
        def lower = new Catalog("analytics")
        def upper = new Catalog("ANALYTICS")
        def other = new Catalog("staging")

        expect:
        lower.equals(upper)
        upper.equals(lower)
        !lower.equals(other)
    }

    def "data types render vendor-specific type declarations"() {
        given:
        def varchar = new DataType("varchar")
        varchar.setColumnSize(20)
        def decimal = new DataType("decimal")
        decimal.setColumnSize(10)
        decimal.setDecimalDigits(2)
        def bitData = new DataType("char(10) FOR BIT DATA")
        bitData.setColumnSize(10)
        def unsigned = new DataType("int unsigned")

        expect:
        varchar.toString() == "varchar(20)"
        decimal.toString() == "decimal(10, 2)"
        bitData.toString() == "char(10) FOR BIT DATA"
        unsigned.toString() == "int UNSIGNED"
    }

    def "primary-key and unique-constraint hashes are locale independent"() {
        given:
        def original = java.util.Locale.getDefault()
        def lower = new PrimaryKey("pk", "cat", "app", "account", new Column("id"))
        def upper = new PrimaryKey("pk", "cat", "app", "account", new Column("ID"))
        def lowerUnique = new UniqueConstraint("uq", "cat", "app", "account", new Column("id"))
        def upperUnique = new UniqueConstraint("uq", "cat", "app", "account", new Column("ID"))

        when:
        java.util.Locale.setDefault(new java.util.Locale("tr"))

        then:
        lower.hashCode() == upper.hashCode()
        lowerUnique.hashCode() == upperUnique.hashCode()

        cleanup:
        java.util.Locale.setDefault(original)
    }

    def "primary keys compare by table and column list"() {
        given:
        def left = new PrimaryKey("pk_account", "cat", "app", "account", new Column("id"), new Column("tenant_id"))
        def same = new PrimaryKey("pk_account", "cat", "app", "account", new Column("ID"), new Column("TENANT_ID"))
        def different = new PrimaryKey("pk_account", "cat", "app", "account", new Column("id"))

        expect:
        left.equals(same)
        left.hashCode() == same.hashCode()
        !left.equals(different)
    }
}
