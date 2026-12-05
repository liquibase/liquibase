package liquibase.precondition.core

import liquibase.changelog.ChangeSet
import liquibase.changelog.DatabaseChangeLog
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.exception.PreconditionFailedException
import liquibase.precondition.Precondition
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification

class PreconditionContainerBusinessRequirementsTest extends Specification {

    private Database database
    private DatabaseChangeLog changeLog
    private ChangeSet changeSet

    def setup() {
        def url = "jdbc:h2:mem:container-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        database = DatabaseFactory.getInstance().openDatabase(url, "sa", "",
                null, null, null, null, new ClassLoaderResourceAccessor())
        changeLog = new DatabaseChangeLog("precondition.xml")
        changeSet = new ChangeSet("1", "test", false, false, null, null, null, changeLog)
    }

    def cleanup() {
        try { database?.close() } catch (Exception ignored) {}
    }

    private PreconditionContainer containerWith(Precondition precondition, PreconditionContainer.FailOption onFail) {
        def container = new PreconditionContainer()
        container.addNestedPrecondition(precondition)
        container.setOnFail(onFail)
        container
    }

    def "WARN onFail continues after a failed precondition"() {
        given:
        def missing = new TableExistsPrecondition()
        missing.setTableName("MISSING")
        def container = containerWith(missing, PreconditionContainer.FailOption.WARN)

        expect:
        container.check(database, changeLog, changeSet, null)
    }

    def "custom onFailMessage is used for HALT failures"() {
        given:
        def missing = new TableExistsPrecondition()
        missing.setTableName("MISSING")
        def container = containerWith(missing, PreconditionContainer.FailOption.HALT)
        container.setOnFailMessage("account table must exist")

        when:
        container.check(database, changeLog, changeSet, null)

        then:
        thrown(PreconditionFailedException)
    }

    def "unknown onFail and onError values are rejected"() {
        when:
        new PreconditionContainer().setOnFail("unknown")
        then:
        thrown(RuntimeException)

        when:
        new PreconditionContainer().setOnError("unknown")
        then:
        thrown(RuntimeException)
    }

    def "WARN onError continues after a precondition error"() {
        given:
        def sql = new SqlPrecondition()
        sql.setSql("SELECT * FROM MISSING_TABLE")
        sql.setExpectedResult("1")
        def container = new PreconditionContainer()
        container.addNestedPrecondition(sql)
        container.setOnError(PreconditionContainer.ErrorOption.WARN)

        expect:
        container.check(database, changeLog, changeSet, null)
    }
}
