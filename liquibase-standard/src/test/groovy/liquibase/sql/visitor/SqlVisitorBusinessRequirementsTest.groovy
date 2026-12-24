package liquibase.sql.visitor

import liquibase.ContextExpression
import liquibase.Labels
import liquibase.database.core.H2Database
import spock.lang.Specification

class SqlVisitorBusinessRequirementsTest extends Specification {

    private H2Database database = new H2Database()

    def "replace visitor replaces all occurrences"() {
        given:
        def visitor = new ReplaceSqlVisitor()
        visitor.setReplace("table_old")
        visitor.setWith("table_new")

        expect:
        visitor.modifySql("SELECT * FROM table_old WHERE table_old.id = 1", database) ==
                "SELECT * FROM table_new WHERE table_new.id = 1"
        visitor.name == "replace"
    }

    def "prepend and append visitors decorate sql"() {
        given:
        def prepend = new PrependSqlVisitor()
        prepend.setValue("/* prepended */")
        def append = new AppendSqlVisitor()
        append.setValue("/* appended */")

        expect:
        prepend.modifySql("SELECT 1", database).startsWith("/* prepended */")
        append.modifySql("SELECT 1", database).endsWith("/* appended */")
    }

    def "append-if-not-present adds only when missing"() {
        given:
        def visitor = new AppendSqlIfNotPresentVisitor()
        visitor.setValue("FOR UPDATE")

        expect:
        visitor.modifySql("SELECT 1", database).contains("FOR UPDATE")
        visitor.modifySql("SELECT 1 FOR UPDATE", database).count("FOR UPDATE") == 1
    }

    def "regexp replace visitor applies a regular expression"() {
        given:
        def visitor = new RegExpReplaceSqlVisitor()
        visitor.setReplace("\\s+")
        visitor.setWith(" ")

        expect:
        visitor.modifySql("SELECT   1", database) == "SELECT 1"
    }

    def "abstract visitor keeps context, label, dbms and rollback metadata"() {
        given:
        def visitor = new ReplaceSqlVisitor()
        visitor.setContexts(new ContextExpression("test"))
        visitor.setLabels(new Labels("v1"))
        visitor.setApplicableDbms(["h2"] as Set)
        visitor.setApplyToRollback(true)

        expect:
        visitor.contexts.toString() == "test"
        visitor.labels.toString() == "v1"
        visitor.applicableDbms.contains("h2")
        visitor.applyToRollback
        visitor.generateCheckSum() != null
    }
}
