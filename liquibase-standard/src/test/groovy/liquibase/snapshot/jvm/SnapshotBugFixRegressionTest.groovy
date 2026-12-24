package liquibase.snapshot.jvm

import liquibase.Scope
import liquibase.database.core.MSSQLDatabase
import liquibase.executor.Executor
import liquibase.executor.ExecutorService
import liquibase.snapshot.DatabaseSnapshot
import liquibase.statement.core.RawParameterizedSqlStatement
import liquibase.structure.core.Schema
import spock.lang.Specification

class SnapshotBugFixRegressionTest extends Specification {

    def "auto increment cache is scoped to database identity"() {
        given:
        def firstDatabase = new MSSQLDatabase()
        def secondDatabase = new MSSQLDatabase()
        def firstExecutor = Mock(Executor) {
            queryForList(_) >> [[SCHEMA_NAME: "one", TABLE_NAME: "first", COLUMN_NAME: "c", START_VALUE: 1L, INCREMENT_BY: 1L]]
        }
        def secondExecutor = Mock(Executor) {
            queryForList(_) >> [[SCHEMA_NAME: "one", TABLE_NAME: "second", COLUMN_NAME: "c", START_VALUE: 2L, INCREMENT_BY: 2L]]
        }
        def executorService = Scope.getCurrentScope().getSingleton(ExecutorService)
        executorService.setExecutor("jdbc", firstDatabase, firstExecutor)
        executorService.setExecutor("jdbc", secondDatabase, secondExecutor)
        def service = new ColumnAutoIncrementService()
        def snapshot = stubbedSnapshot()

        when:
        def first = service.obtainSequencesInformation(firstDatabase, new Schema("cat", "one"), snapshot)
        def second = service.obtainSequencesInformation(secondDatabase, new Schema("cat", "one"), snapshot)

        then:
        first.keySet() == ["one.first.c"] as Set
        second.keySet() == ["one.second.c"] as Set
    }

    def "auto increment cache is scoped to database and schema"() {
        given:
        def database = new MSSQLDatabase()
        def executor = Mock(Executor)
        executor.queryForList(_) >> { RawParameterizedSqlStatement statement ->
            String schema = statement.sql.contains("'one'") ? "one" : "two"
            return [[
                    SCHEMA_NAME: schema,
                    TABLE_NAME: "t",
                    COLUMN_NAME: "c",
                    START_VALUE: 1L,
                    INCREMENT_BY: 1L
            ]]
        }
        def executorService = Scope.getCurrentScope().getSingleton(ExecutorService)
        executorService.setExecutor("jdbc", database, executor)
        def service = new ColumnAutoIncrementService()
        def snapshot = stubbedSnapshot()

        when:
        def first = service.obtainSequencesInformation(database, new Schema("cat", "one"), snapshot)
        def second = service.obtainSequencesInformation(database, new Schema("cat", "two"), snapshot)

        then:
        first.keySet() == ["one.t.c"] as Set
        second.keySet() == ["two.t.c"] as Set
    }

    private DatabaseSnapshot stubbedSnapshot() {
        def scratch = [:]
        Stub(DatabaseSnapshot) {
            getScratchData(_) >> { String key -> scratch[key] }
            setScratchData(_, _) >> { String key, Object value -> scratch[key] = value }
        }
    }
}
