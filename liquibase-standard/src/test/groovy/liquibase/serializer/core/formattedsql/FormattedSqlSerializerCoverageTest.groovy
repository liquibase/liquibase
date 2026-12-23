package liquibase.serializer.core.formattedsql

import liquibase.change.core.CreateTableChange
import liquibase.changelog.ChangeSet
import liquibase.database.core.H2Database
import liquibase.exception.UnexpectedLiquibaseException
import spock.lang.Specification

class FormattedSqlSerializerCoverageTest extends Specification {

    private ChangeSet changeSet(String file = "changelog.h2.sql") {
        def change = new CreateTableChange()
        change.setTableName("t")
        def changeSet = new ChangeSet("1", "author", false, false, file, null, null, null)
        changeSet.addChange(change)
        return changeSet
    }

    def "serialize emits a formatted header and sql"() {
        when:
        def out = new FormattedSqlChangeLogSerializer().serialize(changeSet(), true)

        then:
        out.contains("-- changeset author:1")
        out.contains("CREATE TABLE")
    }

    def "write emits the formatted header and changesets"() {
        given:
        def out = new ByteArrayOutputStream()

        when:
        new FormattedSqlChangeLogSerializer().write([changeSet()], out)

        then:
        out.toString("UTF-8").contains("liquibase formatted sql")
        out.toString("UTF-8").contains("CREATE TABLE")
    }

    def "serializer exposes sql metadata"() {
        given:
        def serializer = new FormattedSqlChangeLogSerializer()

        expect:
        serializer.validFileExtensions == ["sql"] as String[]
        serializer.priority == liquibase.serializer.LiquibaseSerializer.PRIORITY_DEFAULT
        !serializer.getSplitStatementsValue(changeSet())
    }

    def "unknown database file name is rejected"() {
        when:
        new FormattedSqlChangeLogSerializer().serialize(changeSet("changelog.unknown.sql"), true)

        then:
        def error = thrown(UnexpectedLiquibaseException)
        error.message.contains("Unknown database type")
    }

    def "file name without database segment is rejected"() {
        when:
        new FormattedSqlChangeLogSerializer().serialize(changeSet("changelog.sql"), true)

        then:
        def error = thrown(UnexpectedLiquibaseException)
        error.message.contains("*.databaseType.sql")
    }
}
