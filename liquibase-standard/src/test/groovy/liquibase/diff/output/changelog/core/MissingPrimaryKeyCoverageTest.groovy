package liquibase.diff.output.changelog.core

import liquibase.change.core.AddPrimaryKeyChange
import liquibase.database.core.H2Database
import liquibase.database.core.MSSQLDatabase
import liquibase.database.core.PostgresDatabase
import liquibase.diff.output.DiffOutputControl
import liquibase.structure.core.Column
import liquibase.structure.core.Index
import liquibase.structure.core.PrimaryKey
import liquibase.structure.core.Table
import spock.lang.Specification

class MissingPrimaryKeyCoverageTest extends Specification {

    private PrimaryKey primaryKey() {
        def table = new Table("cat", "schema", "t")
        def pk = new PrimaryKey()
        pk.setName("pk")
        pk.setTable(table)
        pk.addColumn(0, new Column("id"))
        return pk
    }

    def "missing primary key produces an add-primary-key change"() {
        given:
        def control = new DiffOutputControl().setIncludeCatalog(true).setIncludeSchema(true)

        when:
        def changes = new MissingPrimaryKeyChangeGenerator().fixMissing(primaryKey(), control,
                new H2Database(), new H2Database(), null)

        then:
        changes.length == 1
        changes[0] instanceof AddPrimaryKeyChange
        ((AddPrimaryKeyChange) changes[0]).tableName == "t"
        ((AddPrimaryKeyChange) changes[0]).columnNames == "id"
    }

    def "mssql non-clustered backing index is propagated"() {
        given:
        def pk = primaryKey()
        def index = new Index("idx")
        index.setRelation(pk.getTable())
        index.setClustered(false)
        pk.setBackingIndex(index)

        when:
        def change = new MissingPrimaryKeyChangeGenerator().fixMissing(pk, new DiffOutputControl(),
                new MSSQLDatabase(), new H2Database(), null)[0] as AddPrimaryKeyChange

        then:
        change.clustered == Boolean.FALSE
    }

    def "postgres clustered backing index is propagated"() {
        given:
        def pk = primaryKey()
        def index = new Index("idx")
        index.setRelation(pk.getTable())
        index.setClustered(true)
        pk.setBackingIndex(index)

        when:
        def change = new MissingPrimaryKeyChangeGenerator().fixMissing(pk, new DiffOutputControl(),
                new PostgresDatabase(), new H2Database(), null)[0] as AddPrimaryKeyChange

        then:
        change.clustered == Boolean.TRUE
    }
}
