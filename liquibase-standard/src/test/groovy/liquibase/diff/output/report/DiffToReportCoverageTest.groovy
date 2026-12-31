package liquibase.diff.output.report

import liquibase.database.Database
import liquibase.diff.DiffResult
import liquibase.diff.ObjectDifferences
import liquibase.diff.StringDiff
import liquibase.diff.compare.CompareControl
import liquibase.snapshot.DatabaseSnapshot
import liquibase.snapshot.SnapshotControl
import liquibase.structure.core.Schema
import liquibase.structure.core.Table
import spock.lang.Specification
import spock.lang.Unroll

class DiffToReportCoverageTest extends Specification {

    private DiffResult diffResult(CompareControl compareControl = new CompareControl()) {
        def database = Mock(Database) {
            supports(_) >> true
        }
        def control = Mock(SnapshotControl) {
            shouldInclude(_) >> true
        }
        def snapshot = Mock(DatabaseSnapshot) {
            getDatabase() >> database
            getSnapshotControl() >> control
        }
        return Mock(DiffResult) {
            getReferenceSnapshot() >> snapshot
            getComparisonSnapshot() >> snapshot
            getCompareControl() >> compareControl
        }
    }

    @Unroll
    def "type names are humanized for #type"() {
        given:
        def report = new DiffToReport(diffResult(), System.out)

        expect:
        report.getTypeName(type) == expected

        where:
        type      | expected
        Table     | "Table(s)"
        Schema    | "Schema(s)"
    }

    def "include schema is false for one comparison"() {
        given:
        def report = new DiffToReport(diffResult(new CompareControl()), System.out)

        expect:
        !report.getIncludeSchema()
    }

    def "changed comparison prints NONE for an empty map"() {
        given:
        def out = new ByteArrayOutputStream()
        def report = new DiffToReport(diffResult(), new PrintStream(out))

        when:
        report.printChangedComparison("Changed Table", [:], new PrintStream(out))

        then:
        out.toString().contains("Changed Table: NONE")
    }

    def "set comparison prints NONE for an empty set"() {
        given:
        def out = new ByteArrayOutputStream()
        def report = new DiffToReport(diffResult(), new PrintStream(out))

        when:
        report.printSetComparison("Missing Table", [] as Set, new PrintStream(out))

        then:
        out.toString().contains("Missing Table: NONE")
    }

    def "set comparison prints schema and object"() {
        given:
        def out = new ByteArrayOutputStream()
        def compareControl = new CompareControl()
        def report = new DiffToReport(diffResult(compareControl), new PrintStream(out))
        def table = new Table("cat", "schema", "t")

        when:
        report.printSetComparison("Missing Table", [table] as Set, new PrintStream(out))

        then:
        out.toString().contains("Missing Table")
        out.toString().contains("t")
    }

    def "string comparison prints equal and differing values"() {
        given:
        def out = new ByteArrayOutputStream()
        def report = new DiffToReport(diffResult(), new PrintStream(out))

        when:
        report.printComparison("Product Version", new StringDiff("1", "2"), new PrintStream(out))
        report.printComparison("Product Name", new StringDiff("x", "x"), new PrintStream(out))

        then:
        out.toString().contains("'1'")
        out.toString().contains("'2'")
        out.toString().contains("EQUAL")
    }

    def "changed comparison prints object differences"() {
        given:
        def out = new ByteArrayOutputStream()
        def report = new DiffToReport(diffResult(), new PrintStream(out))
        def table = new Table("cat", "schema", "t")
        def differences = new ObjectDifferences(new CompareControl(), table, table)
        differences.addDifference("name", "a", "b")

        when:
        report.printChangedComparison("Changed Table", [(table): differences], new PrintStream(out))

        then:
        out.toString().contains("Changed Table:")
        out.toString().contains("a")
        out.toString().contains("b")
    }
}
