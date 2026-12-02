package liquibase.snapshot.jvm

import liquibase.database.core.OracleDatabase
import liquibase.snapshot.CachedRow
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Table
import spock.lang.Specification

class ColumnSnapshotGeneratorOracleBugFixRegressionTest extends Specification {

    def "oracle identity defaults are cleared under a turkish locale"() {
        given:
        def column = new Column("id")
        column.setRelation(new Table("cat", "schema", "t"))
        column.setType(new DataType("NUMBER"))
        def row = new CachedRow([DATA_DEFAULT: "ISEQ\$\$_1.NEXTVAL"])
        def savedLocale = Locale.getDefault()
        def savedDisplay = Locale.getDefault(Locale.Category.DISPLAY)
        def savedFormat = Locale.getDefault(Locale.Category.FORMAT)

        when:
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        def value = new ColumnSnapshotGenerator().readDefaultValue(row, column, new OracleDatabase())

        then:
        value == null

        cleanup:
        Locale.setDefault(savedLocale)
        Locale.setDefault(Locale.Category.DISPLAY, savedDisplay)
        Locale.setDefault(Locale.Category.FORMAT, savedFormat)
    }
}
