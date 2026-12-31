package liquibase

import liquibase.change.CheckSum
import liquibase.changelog.ChangeLogHistoryServiceFactory
import liquibase.changelog.ChangeLogIterator
import liquibase.changelog.ChangeSet
import liquibase.changelog.DatabaseChangeLog
import liquibase.changelog.MockChangeLogHistoryService
import liquibase.changelog.RanChangeSet
import liquibase.database.Database
import liquibase.database.MockDatabaseConnection
import liquibase.database.core.H2Database
import liquibase.database.core.MockDatabase
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.DatabaseException
import liquibase.exception.LiquibaseException
import liquibase.executor.ExecutorService
import liquibase.executor.LoggingExecutor
import liquibase.lockservice.LockService
import liquibase.lockservice.LockServiceFactory
import liquibase.parser.ChangeLogParser
import liquibase.parser.ChangeLogParserFactory
import liquibase.parser.MockChangeLogParser
import liquibase.resource.ClassLoaderResourceAccessor
import liquibase.sdk.resource.MockResourceAccessor
import liquibase.snapshot.SnapshotGeneratorFactory
import liquibase.ui.ConsoleUIService
import spock.lang.Ignore
import spock.lang.Specification

import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.SQLException
import java.util.regex.Matcher
import java.util.regex.Pattern

import static java.lang.String.format
import static org.junit.Assert.*

class LiquibaseTest extends Specification {

    private String setupScopeId
    private MockResourceAccessor mockResourceAccessor
    private static Database mockDatabase
    private LockServiceFactory mockLockServiceFactory
    private LockService mockLockService

    private ChangeLogParserFactory mockChangeLogParserFactory
    private ChangeLogParser mockChangeLogParser
    private DatabaseChangeLog mockChangeLog
    private ChangeLogIterator mockChangeLogIterator

    JdbcConnection h2Connection

    def setup() {
        h2Connection = null;
        mockResourceAccessor = new MockResourceAccessor()
//        mockDatabase = mock(Database.class);
//        mockLockService = mock(LockService.class);
//        mockLockServiceFactory = mock(LockServiceFactory.class);
//        mockChangeLogParserFactory = mock(ChangeLogParserFactory.class);

//        mockChangeLogParser = mock(ChangeLogParser.class);
//        mockChangeLog = mock(DatabaseChangeLog.class);
//        mockChangeLogIterator = mock(ChangeLogIterator.class);
//
//        mockLogger = mock(Logger.class);

//        LockServiceFactory.setInstance(mockLockServiceFactory);
//        when(mockLockServiceFactory.getLockService(any(Database.class))).thenReturn(mockLockService);

        ChangeLogParserFactory.setInstance(mockChangeLogParserFactory)
//        when(mockChangeLogParserFactory.getParser(anyString(), Mockito.isA(ResourceAccessor.class))).thenReturn(mockChangeLogParser);
//        when(mockChangeLogParser.parse(anyString(), any(ChangeLogParameters.class), Mockito.isA(ResourceAccessor.class))).thenReturn(mockChangeLog);

//        LogService.setLoggerFactory(new LoggerFactory() {
//            @Override
//            public Logger getLog(Class clazz) {
//                return mockLogger;
//            }
//
//            @Override
//            public LoggerContext pushContext(String key, Object object) {
//                return new NoOpLoggerContext();
//            }
//
//            @Override
//            public void close() {
//
//            }
//        });

        mockDatabase = new MockDatabase()
        setupScopeId = Scope.enter(null)
        def databaseChangeLog = new DatabaseChangeLog()
        databaseChangeLog.addChangeSet(new ChangeSet(
                "test",
                "test",
                false,
                false,
                "test",
                "",
                "",
                databaseChangeLog));
        ChangeLogParserFactory.getInstance().register(new MockChangeLogParser(changeLogs: [
                "com/example/changelog.mock":
                        databaseChangeLog
        ]))
    }

    def cleanup() {
//        verifyNoMoreInteractions(mockLockService, mockChangeLogParser, mockChangeLog, mockChangeLogIterator); //for no other interactions of normal use objects. Not automatically checking mockDatabase and the *Factory mocks
//        Mockito.reset(mockDatabase, mockLockServiceFactory, mockLockService, mockChangeLogParserFactory, mockChangeLogParser, mockChangeLog, mockChangeLogIterator);
        LockServiceFactory.reset()
        ChangeLogParserFactory.reset()
        Scope.exit(setupScopeId)
        ChangeLogParserFactory.reset()

        if (h2Connection != null) {
            h2Connection.close()
        }
    }


    def testConstructor() throws Exception {
        when:

        MockResourceAccessor resourceAccessor = this.mockResourceAccessor

        Liquibase liquibase = new Liquibase("com/example/test.xml", mockResourceAccessor, mockDatabase)

        then:
        assertNotNull("change log object may not be null", liquibase.getLog())

        assertEquals("correct name of the change log file is returned",
                "com/example/test.xml", liquibase.getChangeLogFile())

        assertSame("ressourceAccessor property is set as requested",
                resourceAccessor, liquibase.getResourceAccessor())

        assertNotNull("parameters list for the change log is not null",
                liquibase.getChangeLogParameters())
        assertEquals("Standard database changelog parameters were not set",
                "DATABASECHANGELOGLOCK",
                liquibase.getChangeLogParameters().getValue("database.databaseChangeLogLockTableName", null)
        )

        assertSame("database object for the change log is set as requested",
                mockDatabase, liquibase.getDatabase())
    }

    def testConstructorChangelogPathsStandardize() throws Exception {
        when:
        Liquibase liquibase = new Liquibase("path\\with\\windows\\separators.xml", mockResourceAccessor, mockDatabase)

        then:
        assertEquals("Windows path separators are translated correctly",
                "path/with/windows/separators.xml", liquibase.getChangeLogFile())

        when:
        liquibase = new Liquibase("path/with/unix/separators.xml", mockResourceAccessor, mockDatabase)
        then:
        assertEquals("Unix path separators are left intact",
                "path/with/unix/separators.xml", liquibase.getChangeLogFile())

        when:
        liquibase = new Liquibase("/absolute/path/remains.xml", mockResourceAccessor, mockDatabase)
        then:
        assertEquals("An absolute path is left intact",
                "/absolute/path/remains.xml", liquibase.getChangeLogFile())
    }

//    @Test
//    public void testConstructorCreateDatabaseInstanceFromConnection() throws LiquibaseException {
//        DatabaseConnection databaseConnection = mock(DatabaseConnection.class);
//        Database database = mockDatabase;
//
//        try {
//            DatabaseFactory.setInstance(mock(DatabaseFactory.class));
//            when(DatabaseFactory.getInstance().findCorrectDatabaseImplementation(databaseConnection)).thenReturn(database);
//
//            Liquibase liquibase = new Liquibase("com/example/test.xml", mockResourceAccessor, databaseConnection);
//            assertSame("Liquibase constructor passing connection did not find the correct database implementation",
//                database, liquibase.getDatabase());
//
//        } finally {
//            DatabaseFactory.reset();
//        }
//    }

    def testGetResourceAccessor() throws LiquibaseException {
        when:
        Liquibase liquibase = new Liquibase("com/example/test.xml", mockResourceAccessor, (Database) mockDatabase)

        then:
        assertSame("ressourceAccessor is set as requested",
                liquibase.getResourceAccessor(), liquibase.getResourceAccessor())
    }

//    @Test
//    public void testSetCurrentDateTimeFunction() throws LiquibaseException {
//        Database database = mockDatabase;
//        String testFunction = "GetMyTime";
//
//        new Liquibase("com/example/test.xml", mockResourceAccessor, database)
//            .getDatabase()
//            .setCurrentDateTimeFunction(testFunction);
//        verify(database).setCurrentDateTimeFunction(testFunction);
//    }

//    @Test(expected = LockException.class)
//    public void testUpdateExceptionGettingLock() throws LiquibaseException {
//
//        doThrow(LockException.class).when(mockLockService).waitForLock();
//
//        Liquibase liquibase = new Liquibase("com/example/test.xml", mockResourceAccessor, mockDatabase);
//        try {
//            liquibase.update((Contexts) null);
//        } finally {
//            verify(mockLockService).waitForLock();
//            //should not call anything else, even releaseLock()
//        }
//    }

//    @Test(expected = ChangeLogParseException.class)
//    public void testUpdateExceptionDoingUpdate() throws LiquibaseException {
//        Contexts contexts = new Contexts("a,b");
//
//        Liquibase liquibase = new Liquibase("com/example/test.xml", mockResourceAccessor, mockDatabase);
//
//        doThrow(ChangeLogParseException.class).when(mockChangeLogParser).parse("com/example/test.xml", liquibase.getChangeLogParameters(), mockResourceAccessor);
//
//        try {
//            liquibase.update(contexts);
//        } finally {
//            verify(mockLockService).waitForLock();
//            verify(mockLockService).releaseLock(); //should still call
//            verify(mockDatabase).setObjectQuotingStrategy(ObjectQuotingStrategy.LEGACY); //should still call
//            verify(mockChangeLogParser).parse("com/example/test.xml", liquibase.getChangeLogParameters(), mockResourceAccessor);
//        }
//
//    }
//
//    @Test
//    /* False positive: We do have an assertion in this test. */
//    @SuppressWarnings("squid:S2699")
//    public void testGetStandardChangelogIterator() throws LiquibaseException {
//        ChangeLogIterator iterator =
//            new Liquibase(
//                "com/example/changelog.xml",
//                mockResourceAccessor,
//                mockDatabase
//            ).getStandardChangelogIterator(
//                new Contexts("a", "b"),
//                new LabelExpression("x", "y"),
//                mockChangeLog
//            );
//        assertListsEqual(new Class[] {ShouldRunChangeSetFilter.class,
//                ContextChangeSetFilter.class,
//                LabelChangeSetFilter.class,
//                DbmsChangeSetFilter.class,
//                IgnoreChangeSetFilter.class},
//                iterator.getChangeSetFilters(), new Assert.AssertFunction() {
//            @Override
//            public void check(String message, Object expected, Object actual) {
//                assertEquals(message, expected, actual.getClass());
//            }
//        });
//    }

    def "legacy update methods with a writer fail for databases which cannot produce SQL output"() {
        given:
        def database = new MockDatabase() {
            @Override
            boolean supportsSqlOutput() {
                return false
            }

            @Override
            String getDisplayName() {
                return "NoSQL Mock"
            }
        }
        def lockService = Mock(LockService)
        LockServiceFactory.setInstance(Mock(LockServiceFactory) {
            getLockService(_) >> lockService
        })
        def liquibase = new Liquibase("com/example/changelog.mock", mockResourceAccessor, database)

        when:
        call(liquibase, new StringWriter())

        then:
        def e = thrown(LiquibaseException)
        e.message == "Generating SQL output is not supported for NoSQL Mock: this database cannot produce SQL output"
        0 * lockService.waitForLock()
        0 * lockService.acquireLock()
        !(Scope.getCurrentScope().getSingleton(ExecutorService).getExecutor("jdbc", database) instanceof LoggingExecutor)

        where:
        call << [
                { Liquibase l, Writer w -> l.update(1, "", w) },
                { Liquibase l, Writer w -> l.update("tag", new Contexts(), w) },
        ]
    }

    /**
     * getDatabaseChangeLog() is a public API that callers can invoke before update() to inspect the
     * changelog; update() then reuses that cached instance rather than reparsing. The parse must still
     * see the database in scope, or DatabaseChangeLog.include()'s check for a changeset already recorded
     * under the pre-#7455 ancestor-walk path silently finds no history and misidentifies it, so update()
     * would try to re-execute a changeset the database already has.
     */
    def "getDatabaseChangeLog called before update still recognizes a changeset run under the old ancestor-walk path"() {
        given:
        def leafXml = '''<databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
            xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
            xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog http://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd">
            <changeSet id="leaf-1" author="t"><createTable tableName="leaf_table"><column name="a" type="int"/></createTable></changeSet>
            </databaseChangeLog>'''
        def intermediateXml = '''<databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
            xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
            xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog http://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd">
            <include file="leaf.xml" relativeToChangelogFile="true"/>
            </databaseChangeLog>'''
        def rootXml = '''<databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
            xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
            xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog http://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd"
            logicalFilePath="root-logical-path">
            <include file="intermediate.xml" relativeToChangelogFile="true"/>
            </databaseChangeLog>'''

        def resourceAccessor = new MockResourceAccessor([
                "com/example/root.xml"        : rootXml,
                "com/example/intermediate.xml": intermediateXml,
                "com/example/leaf.xml"        : leafXml
        ])

        def database = new MockDatabase()
        database.setConnection(new MockDatabaseConnection())
        def historyService = (MockChangeLogHistoryService) Scope.getCurrentScope()
                .getSingleton(ChangeLogHistoryServiceFactory.class).getChangeLogService(database)
        // Simulate a database that already ran leaf-1 under the old, full-ancestor-walk identity -- the
        // path a pre-#7455 Liquibase would have inherited for it from the distant root changelog.
        historyService.ranChangeSets = [
                new RanChangeSet("root-logical-path", "leaf-1", "t", CheckSum.parse("1:a"),
                        new Date(), null, ChangeSet.ExecType.EXECUTED, "desc", "comments",
                        new ContextExpression(), new Labels(), "deployment id")
        ]

        def liquibase = new Liquibase("com/example/root.xml", resourceAccessor, database)

        when: "the caller preloads the changelog before calling update, as getDatabaseChangeLog() allows"
        def preloadedChangeLog = liquibase.getDatabaseChangeLog()
        def leafChangeSet = preloadedChangeLog.getChangeSets().find { it.getId() == "leaf-1" }

        then: "the leaf changeset is still resolved to the path it's actually recorded under"
        leafChangeSet.getFilePath() == "root-logical-path"
    }

    /**
     * include()'s check for a changeset already recorded under the pre-#7455 ancestor-walk path
     * looks up ran changesets via the database in scope. getDatabaseChangeLog() is read-only on a
     * database that has never been migrated, so that lookup must not create the DATABASECHANGELOG
     * table as a side effect of merely preloading the changelog.
     */
    def "getDatabaseChangeLog called before update does not create the changelog table on an empty database"() {
        given:
        // include()'s ranChangeSets lookup only runs while processing an <include>, so the root
        // changelog needs a child to actually exercise the code path being tested here.
        def childXml = '''<databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
            xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
            xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog http://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd">
            <changeSet id="1" author="t"><createTable tableName="example"><column name="a" type="int"/></createTable></changeSet>
            </databaseChangeLog>'''
        def rootXml = '''<databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
            xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
            xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog http://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd">
            <include file="child.xml" relativeToChangelogFile="true"/>
            </databaseChangeLog>'''
        def resourceAccessor = new MockResourceAccessor([
                "com/example/root.xml" : rootXml,
                "com/example/child.xml": childXml
        ])

        Connection connection = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", "")
        Database database = new H2Database()
        database.setConnection(new JdbcConnection(connection))

        def liquibase = new Liquibase("com/example/root.xml", resourceAccessor, database)

        when:
        liquibase.getDatabaseChangeLog()

        then:
        !SnapshotGeneratorFactory.getInstance().hasDatabaseChangeLogTable(database)

        cleanup:
        connection.close()
    }

    static class TestConsoleUIService extends ConsoleUIService {
        private List<String> messages = new ArrayList<>()

        @Override
        void sendMessage(String message) {
            messages.add(message)
        }

        List<String> getMessages() {
            return messages
        }
    }

    /**
     * Convenience helper class for testing Liquibase methods that simply delegate to another.
     * To use, create a subclass that overrides the method delegated to with an implementation that stores whatever params are being passed.
     * After calling the delegating method in your test, assert against the objectToVerify
     */
    static class LiquibaseDelegate extends Liquibase {

        /**
         * If using multiple parameters, store them here
         */
        protected final Map<String, Object> objectsToVerify = new HashMap<>()
        /**
         * If using a single parameter, store in here
         */
        protected Object objectToVerify

        LiquibaseDelegate() throws LiquibaseException {
            super("com/example/changelog.mock", new MockResourceAccessor(), mockDatabase)
        }

        /**
         * Resets the object(s)ToVerify so this delegate can be reused in a test.
         */
        public void reset() {
            objectToVerify = null
            objectsToVerify.clear()
        }
    }
}
