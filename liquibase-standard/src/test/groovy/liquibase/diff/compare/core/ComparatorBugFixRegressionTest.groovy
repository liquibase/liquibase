package liquibase.diff.compare.core

import liquibase.database.Database
import liquibase.diff.compare.DatabaseObjectComparatorChain
import liquibase.structure.core.ForeignKey
import liquibase.structure.core.Index
import liquibase.structure.core.PrimaryKey
import liquibase.structure.core.Table
import liquibase.structure.core.UniqueConstraint
import spock.lang.Specification

class ComparatorBugFixRegressionTest extends Specification {

    def "hashes use locale-independent lowercasing"() {
        given:
        def database = Mock(Database)
        def chain = Mock(DatabaseObjectComparatorChain)
        def table = new Table()
        table.setName("ID")
        def primaryKey = new PrimaryKey()
        primaryKey.setName("ID")
        def index = new Index()
        index.setName("ID")
        def uniqueConstraint = new UniqueConstraint()
        uniqueConstraint.setName("ID")
        def foreignKey = new ForeignKey()
        foreignKey.setName("ID")
        def savedLocale = Locale.getDefault()
        def savedDisplay = Locale.getDefault(Locale.Category.DISPLAY)
        def savedFormat = Locale.getDefault(Locale.Category.FORMAT)

        when:
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))

        then:
        new DefaultDatabaseObjectComparator().hash(table, database, chain)[0] == "id"
        new DefaultDatabaseObjectComparator().hash(new Table().setName("\u0131d"), database, chain)[0] == "id"
        new PrimaryKeyComparator().hash(primaryKey, database, chain)[0] == "id"
        new IndexComparator().hash(index, database, chain)[0] == "id"
        new UniqueConstraintComparator().hash(uniqueConstraint, database, chain)[0] == "id"
        new ForeignKeyComparator().hash(foreignKey, database, chain)[0] == "id"

        cleanup:
        Locale.setDefault(savedLocale)
        Locale.setDefault(Locale.Category.DISPLAY, savedDisplay)
        Locale.setDefault(Locale.Category.FORMAT, savedFormat)
    }
}
