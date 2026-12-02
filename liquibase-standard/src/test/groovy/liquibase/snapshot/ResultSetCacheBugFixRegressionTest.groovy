package liquibase.snapshot

import liquibase.database.Database
import spock.lang.Specification

class ResultSetCacheBugFixRegressionTest extends Specification {

    def "cache keys lowercase identifiers with the root locale"() {
        given:
        def database = Mock(Database) {
            supports(_) >> true
            getSchemaAndCatalogCase() >> liquibase.CatalogAndSchema.CatalogAndSchemaCase.LOWER_CASE
            isCaseSensitive() >> false
        }
        def rowData = new ResultSetCache.RowData("CAT", "I", database, "ID")
        def savedLocale = Locale.getDefault()

        when:
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))

        then:
        rowData.createSchemaKey(database) == "cat.i"
        rowData.createParamsKey(database) == "id"

        cleanup:
        Locale.setDefault(savedLocale)
    }
}
