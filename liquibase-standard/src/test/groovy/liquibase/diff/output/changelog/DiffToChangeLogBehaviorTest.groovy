package liquibase.diff.output.changelog

import liquibase.CatalogAndSchema
import liquibase.change.Change
import liquibase.change.core.CreateIndexChange
import liquibase.change.core.InsertDataChange
import liquibase.change.core.RawSQLChange
import liquibase.change.core.UpdateDataChange
import liquibase.database.core.H2Database
import liquibase.database.core.MSSQLDatabase
import liquibase.diff.compare.CompareControl
import liquibase.diff.output.DiffOutputControl
import liquibase.diff.output.changelog.core.ChangedIndexChangeGenerator
import spock.lang.Specification
import spock.lang.Unroll

class DiffToChangeLogBehaviorTest extends Specification {

    // ---- merged from ChangeGeneratorBugFixRegressionTest.groovy ----


    def "schema-value doctor does not read past a trailing dollar"() {
        given:
        def generator = new ChangedIndexChangeGenerator()
        def method = AbstractChangeGenerator.getDeclaredMethod("doctor", String)
        method.setAccessible(true)

        expect:
        method.invoke(generator, '$') == '$'
        method.invoke(generator, '${env.schema}') == '${env#|#schema}'
    }

    // ---- merged from DiffToChangeLogBugFixRegressionTest.groovy ----


    def "separate-change-set check tolerates a raw change without sql"() {
        given:
        def change = new RawSQLChange()
        change.setSql(null)
        def method = DiffToChangeLog.getDeclaredMethod("useSeparateChangeSets", Change[].class)
        method.setAccessible(true)
        def changeLog = new DiffToChangeLog(new liquibase.diff.output.DiffOutputControl())

        when:
        def result = method.invoke(changeLog, (Object) ([change] as Change[]))

        then:
        result == false
    }

    // ---- merged from ChangeGeneratorCoverageTest.groovy ----


    def "fixSchema converts the comparison schema to the reference schema"() {
        given:
        def generator = new ChangedIndexChangeGenerator()
        def change = new CreateIndexChange()
        change.setSchemaName("cmp_schema")
        def comparisons = [new CompareControl.SchemaComparison(
                new CatalogAndSchema("ref_catalog", "ref_schema"),
                new CatalogAndSchema("cmp_catalog", "cmp_schema"))] as CompareControl.SchemaComparison[]

        when:
        def result = generator.fixSchema([change] as liquibase.change.Change[], comparisons)

        then:
        result == [change] as liquibase.change.Change[]
        change.schemaName == "ref_schema"
    }

    def "fixSchema leaves an unmatched schema untouched"() {
        given:
        def generator = new ChangedIndexChangeGenerator()
        def change = new CreateIndexChange()
        change.setSchemaName("other_schema")
        def comparisons = [new CompareControl.SchemaComparison(
                new CatalogAndSchema("ref_catalog", "ref_schema"),
                new CatalogAndSchema("cmp_catalog", "cmp_schema"))] as CompareControl.SchemaComparison[]

        when:
        generator.fixSchema([change] as liquibase.change.Change[], comparisons)

        then:
        change.schemaName == "other_schema"
    }

    def "fixSchema tolerates a null change array"() {
        expect:
        new ChangedIndexChangeGenerator().fixSchema(null, new CompareControl.SchemaComparison[0]) == null
    }

    // ---- merged from DiffToChangeLogCoverageTest.groovy ----


    private DiffToChangeLog changeLog(boolean skipSorting = false) {
        def log = new DiffToChangeLog(new DiffOutputControl())
        if (skipSorting) {
            def field = DiffToChangeLog.getDeclaredField("skipObjectSorting")
            field.setAccessible(true)
            field.set(log, true)
        }
        return log
    }

    def "explicit author wins over the generated fallback"() {
        given:
        def log = changeLog()
        log.setChangeSetAuthor("custom")

        expect:
        log.getChangeSetAuthor() == "custom"
    }

    def "author falls back to diff-generated when no user name is set"() {
        given:
        def log = changeLog()
        def original = System.getProperty("user.name")
        System.setProperty("user.name", "")

        expect:
        log.getChangeSetAuthor() == "diff-generated"

        cleanup:
        if (original == null) {
            System.clearProperty("user.name")
        } else {
            System.setProperty("user.name", original)
        }
    }

    def "generated ids increment"() {
        given:
        def log = changeLog()
        log.setIdRoot("root")

        when:
        def first = log.generateId([] as Change[])
        def second = log.generateId([] as Change[])

        then:
        first.startsWith("root-1")
        second.startsWith("root-2")
    }

    @Unroll
    def "separate changesets for #label is #expected"() {
        given:
        def log = changeLog()
        def changes = changeTypes.collect { type ->
            if (type == "raw") {
                return new RawSQLChange("SET X Y")
            } else if (type == "ddl") {
                return new RawSQLChange("CREATE TABLE T (id INT)")
            } else if (type == "insert") {
                return new InsertDataChange()
            } else {
                return new UpdateDataChange()
            }
        } as Change[]

        expect:
        log.useSeparateChangeSets(changes) == expected

        where:
        label                | changeTypes           | expected
        "two data changes"   | ["insert", "insert"]  | false
        "two ddl changes"    | ["raw", "raw"]        | false
        "data then ddl"      | ["insert", "raw"]     | false
        "two ddl+data"       | ["raw", "insert"]     | false
        "two real ddl"       | ["ddl", "ddl"]        | true
    }

    def "sorting support depends on the database"() {
        expect:
        !changeLog().supportsSortingObjects(new H2Database())
        changeLog().supportsSortingObjects(new MSSQLDatabase())
        !changeLog(true).supportsSortingObjects(new MSSQLDatabase())
    }
}
