package liquibase

import liquibase.changelog.ChangeLogHistoryServiceFactory
import liquibase.database.core.HsqlDatabase
import liquibase.exception.UnexpectedLiquibaseException
import liquibase.integration.spring.SpringLiquibase
import liquibase.logging.mdc.CustomMdcObject
import liquibase.logging.mdc.MdcManager
import liquibase.logging.mdc.MdcManagerFactory
import liquibase.logging.mdc.MdcObject
import spock.lang.Specification

import java.util.concurrent.ConcurrentHashMap

class ScopeTest extends Specification {

    def "getCurrentScope() creates root scope"() {
        expect:
        Scope.getCurrentScope().describe() == "scope(database=null)"
    }


    def "Nesting Scopes works"() {
        expect:
        Scope.currentScope.describe() == "scope(database=null)"

        assert Scope.currentScope.get("test1", String) == null
        assert Scope.currentScope.get("test2", String) == null
        assert Scope.currentScope.get("test3", String) == null

        Scope.child([test1: "Level 1 A", test2: "Level 1 B"], {
            assert Scope.currentScope.get("test1", String) == "Level 1 A"
            assert Scope.currentScope.get("test2", String) == "Level 1 B"
            assert Scope.currentScope.get("test3", String) == null

            Scope.child(["test1": "Level 2 A", "test3": "Level 2 C"], {
                assert Scope.currentScope.get("test1", String) == "Level 2 A"
                assert Scope.currentScope.get("test2", String) == "Level 1 B"
                assert Scope.currentScope.get("test3", String) == "Level 2 C"
            } as Scope.ScopedRunner)

            assert Scope.currentScope.get("test1", String) == "Level 1 A"
            assert Scope.currentScope.get("test2", String) == "Level 1 B"
            assert Scope.currentScope.get("test3", String) == null

            Scope.child(["test1": "Level 2 X", "test3": "Level 2 Y"], {
                assert Scope.currentScope.get("test1", String) == "Level 2 X"
                assert Scope.currentScope.get("test2", String) == "Level 1 B"
                assert Scope.currentScope.get("test3", String) == "Level 2 Y"

                Scope.child(["test1": "Level 3 D", "test2": "Level 3 E"], {
                    assert Scope.currentScope.get("test1", String) == "Level 3 D"
                    assert Scope.currentScope.get("test2", String) == "Level 3 E"
                    assert Scope.currentScope.get("test3", String) == "Level 2 Y"
                } as Scope.ScopedRunner)
            } as Scope.ScopedRunner)
        } as Scope.ScopedRunner)
    }

    def "start and end works"() {
        def mdcFactory = Scope.currentScope.getSingleton(MdcManagerFactory)
        def existingManager = mdcFactory.getMdcManager()
        def testManager = new TestMdcManager()
        mdcFactory.unregister(existingManager)
        mdcFactory.register(testManager)

        expect:
        Scope.currentScope.describe() == "scope(database=null)"

        assert Scope.currentScope.get("test1", String) == null
        assert Scope.currentScope.get("test2", String) == null
        assert Scope.currentScope.get("test3", String) == null

        def scope1 = Scope.enter(null, [test1: "Level 1 A", test2: "Level 1 B"])
        assert Scope.currentScope.get("test1", String) == "Level 1 A"
        assert Scope.currentScope.get("test2", String) == "Level 1 B"
        assert Scope.currentScope.get("test3", String) == null
        Scope.currentScope.addMdcValue("scope1", "scope1value")
        assert testManager.getValues().containsKey("scope1")

        def scope2 = Scope.enter(null, ["test1": "Level 2 A", "test3": "Level 2 C"])
        assert Scope.currentScope.get("test1", String) == "Level 2 A"
        assert Scope.currentScope.get("test2", String) == "Level 1 B"
        assert Scope.currentScope.get("test3", String) == "Level 2 C"
        Scope.currentScope.addMdcValue("cleanup1", "value1")
        Scope.currentScope.addMdcValue("nocleanup1", "value2", false)
        assert testManager.getValues().containsKey("cleanup1")
        assert testManager.getValues().containsKey("nocleanup1")
        assert testManager.getValues().containsKey("scope1")

        Scope.exit(scope2)
        assert Scope.currentScope.get("test1", String) == "Level 1 A"
        assert Scope.currentScope.get("test2", String) == "Level 1 B"
        assert Scope.currentScope.get("test3", String) == null
        assert !testManager.getValues().containsKey("cleanup1")
        assert testManager.getValues().containsKey("nocleanup1")
        assert testManager.getValues().containsKey("scope1")

        Scope.exit(scope1)
        assert Scope.currentScope.get("test1", String) == null
        assert Scope.currentScope.get("test2", String) == null
        assert Scope.currentScope.get("test3", String) == null
        assert !testManager.getValues().containsKey("scope1")

        cleanup:
        mdcFactory.unregister(testManager)
        mdcFactory.register(existingManager)
    }

    def "cannot end the wrong scope id"() {
        when:
        def scope1 = Scope.enter(null, [test1: "a"])
        def scope2 = Scope.enter(null, [test1: "b"])

        Scope.exit(scope1)

        then:
        def e = thrown(RuntimeException)
        e.message.startsWith("Cannot end scope ")
    }

    def "Constructor passed a null value gives useful error message"() {
        when:
            new Scope(null, Collections.emptyMap());

        then:
        def e = thrown(UnexpectedLiquibaseException)
        e.message == "Cannot pass a null parent to a new Scope. Use Scope.child to correctly create a nested scope"
    }

    def "scope generates deployment ID"() {
        when:
        def scope = Scope.getCurrentScope();
        def deploymentId = scope.getDeploymentId();

        then:
        deploymentId != null && ! deploymentId.isBlank() && ! deploymentId.isEmpty();
        scope.getDeploymentId() == deploymentId;
    }

    def "deprecated deployment id methods work correctly with scope deployment id"() {
        when:
        def database = new HsqlDatabase();
        def scope = Scope.getCurrentScope();
        def deploymentIdScope = scope.getDeploymentId();
        def changeLogHistoryService = Scope.getCurrentScope().getSingleton(ChangeLogHistoryServiceFactory.class).getChangeLogService(database);
        def deploymentIdService1;
        def deploymentIdService2;

        changeLogHistoryService.generateDeploymentId();
        deploymentIdService1 = changeLogHistoryService.getDeploymentId();
        changeLogHistoryService.resetDeploymentId();
        changeLogHistoryService.generateDeploymentId();
        deploymentIdService2 = changeLogHistoryService.getDeploymentId();

        then:
        deploymentIdScope != null && ! deploymentIdScope.isBlank() && ! deploymentIdScope.isEmpty();
        deploymentIdService1 != null && ! deploymentIdService1.isBlank() && ! deploymentIdService1.isEmpty();
        deploymentIdService2 != null && ! deploymentIdService2.isBlank() && ! deploymentIdService2.isEmpty();
        deploymentIdScope == deploymentIdService1;
        deploymentIdScope == deploymentIdService2;
    }

    def "a thread without a scope manager attaches to the existing root scope"() {
        given:
        // A pool thread created before Liquibase initialized (or from another lineage) gets no
        // manager from the InheritableThreadLocal. It must adopt the already-built root instead of
        // bootstrapping a second one with its own context classloader (#6880).
        def mainRoot = rootOf(Scope.getCurrentScope())
        def orphanRoot = null

        when:
        def thread = new Thread({
            Scope.setScopeManager(null)   // simulate a thread that never inherited a manager
            orphanRoot = rootOf(Scope.getCurrentScope())
        })
        thread.start()
        thread.join(30_000)

        then:
        !thread.alive
        orphanRoot.is(mainRoot)
    }

    def "reading the current scope does not bind the root scope to the thread"() {
        expect:
        inUnboundThread {
            Scope.getCurrentScope()
            boundManager()
        } == null
    }

    def "creating a SpringLiquibase bean does not bind the thread"() {
        expect:
        inUnboundThread {
            new SpringLiquibase()
            boundManager()
        } == null
    }

    def "exiting the outermost scope unbinds the thread"() {
        when:
        def bindings = inUnboundThread {
            def insideOuter = null
            def insideInner = null
            Scope.child([outer: "o"], {
                Scope.child([inner: "i"], { insideInner = boundManager() } as Scope.ScopedRunner)
                insideOuter = boundManager()
            } as Scope.ScopedRunner)
            [insideInner, insideOuter, boundManager()]
        }

        then:
        bindings[0] != null
        bindings[1] != null
        bindings[2] == null
    }

    def "a thread started after leaving all scopes does not inherit a scope manager"() {
        expect:
        inUnboundThread {
            Scope.child([key: "value"], {} as Scope.ScopedRunner)
            inNewThread { boundManager() }
        } == null
    }

    def "a scope manager set by the caller stays bound at the root scope: #description"() {
        expect:
        inUnboundThread {
            Scope.setScopeManager(callerManager)
            Scope.child([key: "value"], {} as Scope.ScopedRunner)
            boundManager()
        }.is(callerManager)

        where:
        description                         | callerManager
        "subclass of SingletonScopeManager" | new SingletonScopeManager() {}
        "plain SingletonScopeManager"       | new SingletonScopeManager()
    }

    def "reading the current scope leaves no entry for new threads to inherit"() {
        given: "a thread local that, like the Quarkus native substitution, does not expect null"
        Scope.getCurrentScope()
        def originalThreadLocal = Scope.getScopeManagerThreadLocal()
        Scope.@scopeManager = new NullRejectingThreadLocal()

        expect:
        inNewThread {
            Scope.getCurrentScope()
            inNewThread { THREAD_STARTED }
        } == THREAD_STARTED

        cleanup:
        Scope.@scopeManager = originalThreadLocal
    }

    private static final String THREAD_STARTED = "started"

    private static class NullRejectingThreadLocal extends InheritableThreadLocal<ScopeManager> {
        @Override
        protected ScopeManager childValue(ScopeManager parentValue) {
            return Objects.requireNonNull(parentValue, "childValue called with null")
        }
    }

    private static ScopeManager boundManager() {
        return Scope.getScopeManagerThreadLocal().get()
    }

    /**
     * Runs the closure in a new thread without a scope manager, like a container thread that never used Liquibase.
     */
    private static Object inUnboundThread(Closure closure) {
        return inNewThread { Scope.setScopeManager(null); closure.call() }
    }

    /**
     * Runs the closure in a new thread that inherits the caller's thread locals.
     */
    private static Object inNewThread(Closure closure) {
        def result = null
        Throwable failure = null
        def thread = new Thread({
            try {
                result = closure.call()
            } catch (Throwable t) {
                failure = t
            }
        })
        thread.start()
        thread.join(30_000)
        assert !thread.alive
        if (failure != null) {
            throw failure
        }
        return result
    }

    private static Scope rootOf(Scope scope) {
        while (scope.getParent() != null) {
            scope = scope.getParent()
        }
        return scope
    }

    def "lazy initialization of scope manager for GraalVM compatibility"() {
        when:
        // Reset scope manager to test lazy initialization
        Scope.setScopeManager(null)
        def scope = Scope.getCurrentScope()

        then:
        // Should successfully create scope with lazy initialization
        scope != null
        scope.getResourceAccessor() != null
        scope.getUI() != null
        scope.getServiceLocator() != null
    }

    def "threadLocal inheritance for child threads"() {
        given:
        def inheritableValue = "inheritableValue"
        def scopeId = Scope.enter(null, [inheritableKey: inheritableValue])
        def childThreadValue = null

        when:
        // Create a child thread while scope is active - should inherit parent scope
        def childThread = Thread.start {
            childThreadValue = Scope.getCurrentScope().get("inheritableKey", String)
        }
        childThread.join(5000) // Wait up to 5 seconds

        then:
        // Child thread should inherit parent scope values through InheritableThreadLocal
        childThreadValue == inheritableValue

        cleanup:
        Scope.exit(scopeId)
    }

    def "concurrent scope access is thread safe"() {
        given:
        def threadCount = 10
        def errors = Collections.synchronizedList([])
        def latch = new java.util.concurrent.CountDownLatch(threadCount)

        when:
        // Create multiple threads that concurrently create and use scopes
        def threads = (0..<threadCount).collect { threadId ->
            Thread.start {
                try {
                    Scope.child([threadId: threadId], {
                        def currentScope = Scope.getCurrentScope()
                        def retrievedId = currentScope.get("threadId", Integer)
                        if (retrievedId != threadId) {
                            errors.add("Thread ${threadId} got wrong value: ${retrievedId}")
                        }
                    } as Scope.ScopedRunner)
                } catch (Exception e) {
                    errors.add("Thread ${threadId} failed: ${e.message}")
                } finally {
                    latch.countDown()
                }
            }
        }

        // Wait for all threads to complete
        def completed = latch.await(10, java.util.concurrent.TimeUnit.SECONDS)
        threads.each { it.join(1000) }

        then:
        completed
        errors.isEmpty()
    }

    def "mdc values added by child thread in a child scope are cleaned up"() {
        given:
        def mdcFactory = Scope.currentScope.getSingleton(MdcManagerFactory)
        def existingManager = mdcFactory.getMdcManager()
        def testManager = new TestMdcManager()
        mdcFactory.unregister(existingManager)
        mdcFactory.register(testManager)
        def errors = Collections.synchronizedList([])

        def scopeId = Scope.enter(null, [:])

        when:
        def childThread = Thread.start {
            try {
                Scope.child([:], {
                    Scope.getCurrentScope().addMdcValue("childKey", "childValue", true)
                    if (!testManager.getValues().containsKey("childKey")) {
                        errors.add("childKey missing while child scope active")
                    }
                } as Scope.ScopedRunner)
                // After exiting child scope, it should be cleaned up on the child thread
                if (testManager.getValues().containsKey("childKey")) {
                    errors.add("childKey not cleaned up after child scope exit")
                }
            } catch (Exception e) {
                errors.add("Child thread failed: ${e.message}")
            }
        }
        childThread.join()

        Scope.exit(scopeId)

        then:
        errors.isEmpty()

        cleanup:
        mdcFactory.unregister(testManager)
        mdcFactory.register(existingManager)
    }

    def "parent exit must not close a child thread's MDC entry under a shared inherited scope"() {
        given:
        def mdcFactory = Scope.currentScope.getSingleton(MdcManagerFactory)
        def existingManager = mdcFactory.getMdcManager()
        def testManager = new TestMdcManager()
        mdcFactory.unregister(existingManager); mdcFactory.register(testManager)
        def added = new java.util.concurrent.CountDownLatch(1)
        def parentExited = new java.util.concurrent.CountDownLatch(1)
        def present = new java.util.concurrent.atomic.AtomicBoolean(false)
        def childError = new java.util.concurrent.atomic.AtomicReference<Throwable>()
        def scopeId = Scope.enter(null, [:])       // parent scope; child inherits the same scopeId

        when:
        def child = Thread.start {
            try {
                Scope.getCurrentScope().addMdcValue("sharedKey", "v", true)
                added.countDown()
                if (!parentExited.await(30, java.util.concurrent.TimeUnit.SECONDS)) {
                    throw new IllegalStateException("timed out waiting for parent to exit its scope")
                }
                present.set(testManager.getValues().containsKey("sharedKey"))
            } catch (Throwable t) {
                childError.set(t)
            }
        }
        def childRegistered = added.await(30, java.util.concurrent.TimeUnit.SECONDS)
        Scope.exit(scopeId)                         // parent exits the shared scope first
        parentExited.countDown()
        child.join(30000)

        then:
        childRegistered
        !child.isAlive()
        childError.get() == null
        present.get()                               // main: false, PR: true

        cleanup:
        mdcFactory.unregister(testManager); mdcFactory.register(existingManager)
    }

    def "custom scope manager can be set"() {
        given:
        def customManager = new SingletonScopeManager()
        def customScope = new Scope(Scope.getCurrentScope(), [:])
        customManager.setCurrentScope(customScope)

        when:
        Scope.setScopeManager(customManager)
        def currentScope = Scope.getCurrentScope()

        then:
        currentScope.getScopeId() == customScope.getScopeId()

        cleanup:
        // Reset to default
        Scope.setScopeManager(null)
    }

    private class TestMdcManager implements MdcManager {

        private Map<String, Object> values = new ConcurrentHashMap<>()

        @Override
        MdcObject put(String key, String value) {
            return put(key, (Object) value)
        }

        @Override
        MdcObject put(String key, String value, boolean removeWhenScopeExits) {
            return put(key, (Object) value)
        }

        @Override
        MdcObject put(String key, Map<String, Object> values, boolean removeWhenScopeExits) {
            return put(key, (Object) values)
        }

        @Override
        MdcObject put(String key, Map<String, Object> values) {
            return put(key, (Object) values)
        }

        @Override
        MdcObject put(String key, List<? extends CustomMdcObject> values) {
            return put(key, (Object) values)
        }

        @Override
        MdcObject put(String key, CustomMdcObject customMdcObject) {
            return put(key, (Object) customMdcObject)
        }

        @Override
        MdcObject put(String key, CustomMdcObject customMdcObject, boolean removeWhenScopeExits) {
            return put(key, (Object) customMdcObject)
        }

        MdcObject put(String key, Object object) {
            this.values.put(key, object)
            return new MdcObject(key, object)
        }

        @Override
        void remove(String key) {
            values.remove(key)
        }

        @Override
        void clear() {
            values.clear()
        }

        @Override
        int getPriority() {
            return Integer.MAX_VALUE
        }

        @Override
        Map<String, Object> getAll() {
            return Collections.unmodifiableMap(values)
        }

        Map<String, Object> getValues() {
            return values
        }
    }
}
