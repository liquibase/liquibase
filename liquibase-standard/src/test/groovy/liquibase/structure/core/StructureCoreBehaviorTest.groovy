package liquibase.structure.core

import spock.lang.Specification
import spock.lang.Unroll

class StructureCoreBehaviorTest extends Specification {

    def "index constructor sets relation and columns"() {
        given:
        def column = new Column("id")

        when:
        def index = new Index("idx", "cat", "schema", "table", column)

        then:
        index.name == "idx"
        index.relation.name == "table"
        index.columns == [column]
        column.relation == index.relation
    }

    def "index relation propagates to columns without relations"() {
        given:
        def table = new Table("cat", "schema", "table")
        def column = new Column("id")
        def index = new Index("idx")
        index.setColumns([column])

        when:
        index.setRelation(table)

        then:
        column.relation == table
    }

    def "index compareTo orders by relation and then name"() {
        given:
        def first = new Index("a", null, null, "t")
        def second = new Index("b", null, null, "t")
        def otherTable = new Index("a", null, null, "u")

        expect:
        first.compareTo(second) < 0
        first.compareTo(otherTable) != 0
        first.compareTo(first) == 0
    }

    def "foreign key constructor and columns are wired"() {
        given:
        def base = new Column("id")
        def foreignKey = new ForeignKey("fk", "cat", "schema", "table", base)

        expect:
        foreignKey.name == "fk"
        foreignKey.foreignKeyTable.name == "table"
        foreignKey.foreignKeyColumns == [base]
        foreignKey.containingObjects.contains(base)
    }

    def "foreign key addPrimaryKeyColumn initializes relation"() {
        given:
        def primaryTable = new Table("cat", "schema", "pt")
        def column = new Column("id")
        def foreignKey = new ForeignKey("fk")
        foreignKey.setPrimaryKeyTable(primaryTable)
        foreignKey.setPrimaryKeyColumns([])

        when:
        foreignKey.addPrimaryKeyColumn(column)

        then:
        foreignKey.primaryKeyColumns == [column]
        column.relation == primaryTable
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

    def "foreign key column setters accept null lists"() {
        given:
        def foreignKey = new ForeignKey("fk")

        when:
        foreignKey.setPrimaryKeyColumns(null)
        foreignKey.setForeignKeyColumns(null)

        then:
        foreignKey.primaryKeyColumns == null
        foreignKey.foreignKeyColumns == null
    }

    def "index accepts a null column list and can add the first column"() {
        given:
        def index = new Index("idx")
        def column = new Column("id")

        when:
        index.setColumns(null)
        index.addColumn(column)

        then:
        index.columns == [column]
    }

    def "column accessors round-trip"() {
        given:
        def table = new Table("cat", "schema", "t")
        def column = new Column("c")

        when:
        column.setRelation(table)
        column.setDescending(true)
        column.setComputed(true)

        then:
        column.relation == table
        column.descending
        column.computed
    }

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

    @Unroll
    def "schema toString handles default and named schemas (#defaulted)"() {
        given:
        def schema = new Schema("cat", "s")
        schema.setDefault(defaulted)

        expect:
        schema.toString() != null
        schema.isDefault() == defaulted

        where:
        defaulted << [true, false]
    }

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
        !left.equals(differentColumns)
        left.compareTo(differentColumns) != 0
    }

    def "unique constraints with different names on the same columns stay distinct"() {
        given: "same table and columns, different constraint names"
        def first = new UniqueConstraint("uq_a", "cat", "app", "account", new Column("c1"))
        def second = new UniqueConstraint("uq_b", "cat", "app", "account", new Column("c1"))
        def sameNameOtherCase = new UniqueConstraint("UQ_A", "cat", "app", "account", new Column("C1"))

        expect: "the name is part of the identity, case-insensitively"
        !first.equals(second)
        first.hashCode() != second.hashCode()
        first.equals(sameNameOtherCase)
        first.hashCode() == sameNameOtherCase.hashCode()
        [first, second] as HashSet == [first, second] as HashSet
        ([first, second] as HashSet).size() == 2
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

    def "catalogs compare case-insensitively"() {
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

    def "primary keys compare by table and column list"() {
        given:
        def left = new PrimaryKey("pk_account", "cat", "app", "account", new Column("id"), new Column("tenant_id"))
        def same = new PrimaryKey("pk_account", "cat", "app", "account", new Column("id"), new Column("tenant_id"))
        def caseVariant = new PrimaryKey("pk_account", "cat", "app", "account", new Column("ID"), new Column("TENANT_ID"))
        def different = new PrimaryKey("pk_account", "cat", "app", "account", new Column("id"))

        expect:
        left.equals(same)
        left.hashCode() == same.hashCode()
        !left.equals(caseVariant)
        !left.equals(different)
    }

    def "primary key hash is name-free, case-sensitive on columns and null-safe"() {
        given:
        def first = new PrimaryKey("pk_one", "cat", "app", "account", new Column("id"))
        def second = new PrimaryKey("pk_two", "cat", "app", "account", new Column("id"))
        def otherCase = new PrimaryKey("pk_one", "cat", "app", "account", new Column("ID"))
        def tableless = new PrimaryKey()

        expect: "different names on equal content share the hash (equals ignores the name)"
        first.equals(second)
        first.hashCode() == second.hashCode()

        and: "column case stays significant"
        !first.equals(otherCase)

        and: "no NPE without a table"
        tableless.hashCode() == tableless.hashCode()
    }

    def "primary keys with equal content hash equally under the tr locale"() {
        given: "main compares primary keys case-sensitively and never case-folds in the hash"
        def original = java.util.Locale.getDefault()
        def first = new PrimaryKey("pk_id", "cat", "app", "account", new Column("id"))
        def second = new PrimaryKey("pk_id", "cat", "app", "account", new Column("id"))

        when:
        java.util.Locale.setDefault(new java.util.Locale("tr"))

        then:
        first.hashCode() == second.hashCode()

        cleanup:
        java.util.Locale.setDefault(original)
    }

    def "unique-constraint hashes of case-variant names match under the tr locale"() {
        given: "uq_id and UQ_ID are equal constraints, so their hashes must fold with Locale.ROOT"
        def original = java.util.Locale.getDefault()
        def lowerUnique = new UniqueConstraint("uq_id", "cat", "app", "account", new Column("id"))
        def upperUnique = new UniqueConstraint("UQ_ID", "cat", "app", "account", new Column("ID"))

        when:
        java.util.Locale.setDefault(new java.util.Locale("tr"))

        then:
        lowerUnique.equals(upperUnique)
        lowerUnique.hashCode() == upperUnique.hashCode()

        cleanup:
        java.util.Locale.setDefault(original)
    }

    def "index accepts a null column list with a table relation set"() {
        given:
        def index = new Index("idx")
        index.setRelation(new Table("cat", "schema", "t"))

        when:
        index.setColumns(null)

        then:
        noExceptionThrown()
        index.columns == null
    }
}
