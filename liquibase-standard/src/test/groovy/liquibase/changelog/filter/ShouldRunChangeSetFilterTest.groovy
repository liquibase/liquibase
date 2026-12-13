package liquibase.changelog.filter

import liquibase.Scope
import liquibase.change.CheckSum
import liquibase.changelog.ChangeSet
import liquibase.changelog.DatabaseChangeLog
import liquibase.changelog.RanChangeSet
import liquibase.database.Database
import liquibase.exception.DatabaseException
import liquibase.executor.Executor
import liquibase.executor.ExecutorService
import spock.lang.Specification

import java.util.Date

import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertTrue

class ShouldRunChangeSetFilterTest extends Specification {

    Database database;

    def setup() {
        database = Mock(Database.class);
    }

    void accepts_noneRun() throws DatabaseException {
        when:
        database.getRanChangeSetList() >> new ArrayList<RanChangeSet>()

        ShouldRunChangeSetFilter filter = new ShouldRunChangeSetFilter(database);

        then:
        assertTrue(filter.accepts(new ChangeSet("1", "testAuthor", false, false, "path/changelog", null, null, null)).isAccepted());
    }

    void does_NOT_accept_empty_path_history_row_for_empty_logical_path_changelog() throws DatabaseException {
        given: "a changelog with an empty logicalFilePath and a history row stored with an empty FILENAME"
        def changeLog = new liquibase.changelog.DatabaseChangeLog()
        changeLog.setPhysicalFilePath("path/changelog")
        changeLog.setLogicalFilePath("")
        def changeSet = new ChangeSet("1", "testAuthor", false, false, "path/changelog", null, null, changeLog)
        def ranChangeSet = new RanChangeSet("", "1", "testAuthor", null, new Date(), null, ChangeSet.ExecType.EXECUTED, null, null, null, null, null, null)
        database.getRanChangeSetList() >> [ranChangeSet]

        when:
        ShouldRunChangeSetFilter filter = new ShouldRunChangeSetFilter(database)

        then:
        assertFalse("empty-path history row must match the changeset", filter.accepts(changeSet).isAccepted())
    }

    void accepts_empty_path_history_row_only_for_empty_logical_path_changelog() throws DatabaseException {
        given: "a changelog with a real logical path must not match empty-path rows"
        def changeLog = new liquibase.changelog.DatabaseChangeLog()
        changeLog.setPhysicalFilePath("path/changelog")
        changeLog.setLogicalFilePath("logical.xml")
        def changeSet = new ChangeSet("1", "testAuthor", false, false, "path/changelog", null, null, changeLog)
        def ranChangeSet = new RanChangeSet("", "1", "testAuthor", null, new Date(), null, ChangeSet.ExecType.EXECUTED, null, null, null, null, null, null)
        database.getRanChangeSetList() >> [ranChangeSet]

        when:
        ShouldRunChangeSetFilter filter = new ShouldRunChangeSetFilter(database)

        then:
        assertTrue(filter.accepts(changeSet).isAccepted())
    }

    void accepts_empty_path_row_when_logical_path_attribute_is_absent() throws DatabaseException {
        given: "no logicalFilePath attribute at all; an empty history row must not match"
        def changeLog = new liquibase.changelog.DatabaseChangeLog()
        changeLog.setPhysicalFilePath("path/changelog")
        def changeSet = new ChangeSet("1", "testAuthor", false, false, "path/changelog", null, null, changeLog)
        def ranChangeSet = new RanChangeSet("", "1", "testAuthor", null, new Date(), null, ChangeSet.ExecType.EXECUTED, null, null, null, null, null, null)
        database.getRanChangeSetList() >> [ranChangeSet]

        when:
        ShouldRunChangeSetFilter filter = new ShouldRunChangeSetFilter(database)

        then:
        assertTrue(filter.accepts(changeSet).isAccepted())
    }

    void accepts_changeset_with_own_logical_path_despite_empty_root() throws DatabaseException {
        given: "root has explicitly empty logicalFilePath, the changeset overrides it"
        def changeLog = new liquibase.changelog.DatabaseChangeLog()
        changeLog.setPhysicalFilePath("path/changelog")
        changeLog.setLogicalFilePath("")
        def changeSet = new ChangeSet("1", "testAuthor", false, false, "path/changelog", null, null, changeLog)
        changeSet.setLogicalFilePath("separate.xml")
        def ranChangeSet = new RanChangeSet("", "1", "testAuthor", null, new Date(), null, ChangeSet.ExecType.EXECUTED, null, null, null, null, null, null)
        database.getRanChangeSetList() >> [ranChangeSet]

        when:
        ShouldRunChangeSetFilter filter = new ShouldRunChangeSetFilter(database)

        then:
        assertTrue(filter.accepts(changeSet).isAccepted())
    }

    void accepts() throws DatabaseException {
        when:
        given_a_database_with_two_executed_changesets();
        ShouldRunChangeSetFilter filter = new ShouldRunChangeSetFilter(database);

        then:
        assertFalse("Already ran changeset should not be accepted", filter.accepts(new ChangeSet("1", "testAuthor", false, false, "path/changelog", null, null, null)).isAccepted());
        assertTrue("AlwaysRun changesets should always be accepted", filter.accepts(new ChangeSet("1", "testAuthor", true, false, "path/changelog", null, null, null)).isAccepted());
        assertTrue("RunOnChange changed changeset should be accepted", filter.accepts(new ChangeSet("1", "testAuthor", false, true, "path/changelog", null, null, null)).isAccepted());
        assertTrue("ChangeSet with different id should be accepted", filter.accepts(new ChangeSet("3", "testAuthor", false, false, "path/changelog", null, null, null)).isAccepted());
        assertTrue("ChangeSet with different author should be accepted", filter.accepts(new ChangeSet("1", "otherAuthor", false, false, "path/changelog", null, null, null)).isAccepted());
        assertTrue("ChangSet with different path should be accepted", filter.accepts(new ChangeSet("1", "testAuthor", false, false, "other/changelog", null, null, null)).isAccepted());
    }

    void does_NOT_accept_current_changeset_with_classpath_prefix() throws DatabaseException {
        when:
        given_a_database_with_two_executed_changesets();
        ChangeSet changeSetWithClasspathPrefix = new ChangeSet("1", "testAuthor", false, false, "classpath:path/changelog", null, null, null);

        ShouldRunChangeSetFilter filter = new ShouldRunChangeSetFilter(database, true);

        then:
        assertFalse(filter.accepts(changeSetWithClasspathPrefix).isAccepted());
    }

    void does_NOT_accept_current_changeset_when_inserted_changeset_has_classpath_prefix() throws DatabaseException {
        when:
        given_a_database_with_two_executed_changesets();
        ChangeSet changeSet = new ChangeSet("2", "testAuthor", false, false, "path/changelog", null, null, null);

        ShouldRunChangeSetFilter filter = new ShouldRunChangeSetFilter(database, true);

        then:
        assertFalse(filter.accepts(changeSet).isAccepted());
    }

    void does_NOT_accept_current_changeset_when_both_have_classpath_prefix() throws DatabaseException {
        when:
        given_a_database_with_two_executed_changesets();
        ChangeSet changeSet = new ChangeSet("2", "testAuthor", false, false, "classpath:path/changelog", null, null, null);

        ShouldRunChangeSetFilter filter = new ShouldRunChangeSetFilter(database, true);

        then:
        assertFalse(filter.accepts(changeSet).isAccepted());
    }

//    public void should_decline_not_changed_changeset_when_has_run_on_change() throws DatabaseException {
//        when:
//        given_a_database_with_one_twice_executed_changeset();
//
//        ShouldRunChangeSetFilter filter = new ShouldRunChangeSetFilter(database);
//
//        then:
//        assertFalse("RunOnChange not changed changeset should NOT be accepted", filter.accepts(new ChangeSet("1", "testAuthor", false, true, "path/changelog", null, null, null)).isAccepted());
//    }


    private Database given_a_database_with_two_executed_changesets() throws DatabaseException {
        ArrayList<RanChangeSet> ranChanges = new ArrayList<RanChangeSet>();
        RanChangeSet ranChangeSet1 = new RanChangeSet("path/changelog", "1", "testAuthor", CheckSum.parse("12345"), new Date(), null, null, null, null, null, null, null);
        ranChangeSet1.setOrderExecuted(1);
        ranChanges.add(ranChangeSet1);
        RanChangeSet ranChangeSet2 = new RanChangeSet("classpath:path/changelog", "2", "testAuthor", CheckSum.parse("12345"), new Date(), null, null, null, null, null, null, null);
        ranChangeSet2.setOrderExecuted(2);
        ranChanges.add(ranChangeSet2);

        return mock_database(ranChanges);
    }

    private Database mock_database(List<RanChangeSet> ranChanges) throws DatabaseException {
        database.getRanChangeSetList() >> ranChanges;
        database.getDatabaseChangeLogTableName() >> "DATABASECHANGELOG";
        database.getDefaultSchemaName() >> null

        Executor template = Mock(Executor.class);
        template.update(_) >> 1

        Scope.currentScope.getSingleton(ExecutorService.class).setExecutor("jdbc", database, template);
        return database;
    }

    private Database given_a_database_with_one_twice_executed_changeset() throws DatabaseException {
        ArrayList<RanChangeSet> ranChanges = new ArrayList<RanChangeSet>()
        RanChangeSet ranChangeSet1 = new RanChangeSet("path/changelog", "1", "testAuthor", CheckSum.parse("not_matched_checksum"), new Date(100000), null, null, null, null, null, null, null)
        ranChangeSet1.setOrderExecuted(1)
        ranChanges.add(ranChangeSet1)
        RanChangeSet ranChangeSet2 = new RanChangeSet("path/changelog", "1", "testAuthor", CheckSum.parse("9:d41d8cd98f00b204e9800998ecf8427e"), new Date(100000 + 5), null, null, null, null, null, null, null)
        ranChangeSet2.setOrderExecuted(2)
        ranChanges.add(ranChangeSet2)

        return mock_database(ranChanges)
    }


    void should_decline_not_changed_changeset_when_has_run_on_change() throws DatabaseException {
        when:
        given_a_database_with_one_twice_executed_changeset()
        ShouldRunChangeSetFilter filter = new ShouldRunChangeSetFilter(database)

        then:
        ChangeSet changeSet = new ChangeSet("1", "testAuthor", false, true, "path/changelog", null, null, null)
        assertFalse("RunOnChange not changed changeset should NOT be accepted", filter.accepts(changeSet).isAccepted())
    }
}
