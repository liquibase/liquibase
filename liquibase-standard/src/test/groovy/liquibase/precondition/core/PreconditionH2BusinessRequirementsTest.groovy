package liquibase.precondition.core

import liquibase.changelog.ChangeSet
import liquibase.changelog.DatabaseChangeLog
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.exception.PreconditionFailedException
import liquibase.precondition.Precondition
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification

import java.sql.Connection
import java.sql.DriverManager
import java.sql.Statement

class PreconditionH2BusinessRequirementsTest extends Specification {

    private Database database
    private DatabaseChangeLog changeLog
    private ChangeSet changeSet
    private String url

    def setup() {
        url = "jdbc:h2:mem:precondition-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        database = DatabaseFactory.getInstance().openDatabase(url, "sa", "",
                null, null, null, null, new ClassLoaderResourceAccessor())
        changeLog = new DatabaseChangeLog("precondition.xml")
        changeSet = new ChangeSet("1", "test", false, false, null, null, null, changeLog)
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement s = c.createStatement()) {
            s.execute("CREATE TABLE ACCOUNT (id INT PRIMARY KEY, name VARCHAR(50))")
            s.execute("CREATE TABLE CHILD (id INT, account_id INT, CONSTRAINT fk_child_account FOREIGN KEY (account_id) REFERENCES ACCOUNT(id))")
            s.execute("CREATE TABLE EMPTY (id INT)")
            s.execute("CREATE INDEX idx_account_name ON ACCOUNT(name)")
            s.execute("CREATE VIEW ACTIVE_ACCOUNT AS SELECT id FROM ACCOUNT")
            s.execute("CREATE SEQUENCE account_seq START WITH 1")
            s.execute("INSERT INTO ACCOUNT (id, name) VALUES (1, 'a')")
        }
    }

    def cleanup() {
        try { database?.close() } catch (Exception ignored) {}
    }

    private void passes(Precondition precondition) {
        precondition.check(database, changeLog, changeSet, null)
    }

    def "object existence preconditions accept live H2 objects"() {
        given:
        def table = new TableExistsPrecondition()
        table.setTableName("ACCOUNT")
        def column = new ColumnExistsPrecondition()
        column.setTableName("ACCOUNT")
        column.setColumnName("NAME")
        def index = new IndexExistsPrecondition()
        index.setTableName("ACCOUNT")
        index.setIndexName("IDX_ACCOUNT_NAME")
        def pk = new PrimaryKeyExistsPrecondition()
        pk.setTableName("ACCOUNT")
        def fk = new ForeignKeyExistsPrecondition()
        fk.setForeignKeyTableName("CHILD")
        fk.setForeignKeyName("FK_CHILD_ACCOUNT")
        def view = new ViewExistsPrecondition()
        view.setViewName("ACTIVE_ACCOUNT")
        def sequence = new SequenceExistsPrecondition()
        sequence.setSequenceName("ACCOUNT_SEQ")

        expect:
        passes(table)
        passes(column)
        passes(index)
        passes(pk)
        passes(fk)
        passes(view)
        passes(sequence)
    }

    def "missing table fails with a precondition error"() {
        when:
        def missing = new TableExistsPrecondition()
        missing.setTableName("MISSING")
        passes(missing)

        then:
        thrown(PreconditionFailedException)
    }

    def "empty and row-count preconditions reflect table data"() {
        given:
        def empty = new TableIsEmptyPrecondition()
        empty.setTableName("EMPTY")
        def rowCount = new RowCountPrecondition()
        rowCount.setTableName("ACCOUNT")
        rowCount.setExpectedRows(1L)
        def wrongCount = new RowCountPrecondition()
        wrongCount.setTableName("ACCOUNT")
        wrongCount.setExpectedRows(2L)

        expect:
        passes(empty)
        passes(rowCount)
        when:
        passes(wrongCount)
        then:
        thrown(PreconditionFailedException)
    }

    def "and, or, not and sql preconditions compose"() {
        given:
        def table = new TableExistsPrecondition()
        table.setTableName("ACCOUNT")
        def missing = new TableExistsPrecondition()
        missing.setTableName("MISSING")
        def child = new TableExistsPrecondition()
        child.setTableName("CHILD")
        def andPrecondition = new AndPrecondition()
        andPrecondition.addNestedPrecondition(table)
        andPrecondition.addNestedPrecondition(child)
        def orPrecondition = new OrPrecondition()
        orPrecondition.addNestedPrecondition(missing)
        orPrecondition.addNestedPrecondition(table)
        def notPrecondition = new NotPrecondition()
        notPrecondition.addNestedPrecondition(missing)
        def sql = new SqlPrecondition()
        sql.setSql("SELECT COUNT(*) FROM ACCOUNT")
        sql.setExpectedResult("1")

        expect:
        passes(andPrecondition)
        passes(orPrecondition)
        passes(notPrecondition)
        passes(sql)
    }

    def "dbms precondition matches the live database short name"() {
        given:
        def precondition = new DBMSPrecondition()
        precondition.setType("h2")

        expect:
        passes(precondition)
    }
}
