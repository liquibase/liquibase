package liquibase.precondition.core

import liquibase.database.ObjectQuotingStrategy
import spock.lang.Specification
import spock.lang.Unroll

/**
 * Regression tests for #7423: preconditions with missing required attributes
 * must report validation errors instead of failing later with a
 * NullPointerException or a nonsense message at check() time.
 */
class PreconditionValidationTest extends Specification {

    @Unroll
    def "#precondition.class.simpleName validate reports missing #field"() {
        expect:
        def errors = precondition.validate(null)
        errors.hasErrors()
        errors.getErrorMessages().any { it.contains(field) }

        where:
        precondition                                | field
        new ChangeLogPropertyDefinedPrecondition()  | "property"
        new ColumnExistsPrecondition()              | "tableName"
        new ColumnExistsPrecondition()              | "columnName"
        new DBMSPrecondition()                      | "type"
        new ForeignKeyExistsPrecondition()          | "foreignKeyName"
        new ObjectQuotingStrategyPrecondition()     | "strategy"
        new RunningAsPrecondition()                 | "username"
        new SequenceExistsPrecondition()            | "sequenceName"
        new SqlPrecondition()                       | "sql"
        new SqlPrecondition()                       | "expectedResult"
        new TableExistsPrecondition()               | "tableName"
        new ViewExistsPrecondition()                | "viewName"
    }

    @Unroll
    def "#precondition.class.simpleName validate passes when required fields are set"() {
        expect:
        !precondition.validate(null).hasErrors()

        where:
        precondition << [
                new ChangeLogPropertyDefinedPrecondition(property: "my.property"),
                new ColumnExistsPrecondition(tableName: "person", columnName: "name"),
                new DBMSPrecondition(type: "oracle"),
                new ForeignKeyExistsPrecondition(foreignKeyName: "fk_person_address"),
                new ObjectQuotingStrategyPrecondition(strategy: ObjectQuotingStrategy.QUOTE_ALL_OBJECTS),
                new RunningAsPrecondition(username: "liquibase"),
                new SequenceExistsPrecondition(sequenceName: "person_seq"),
                new SqlPrecondition(sql: "select count(*) from person", expectedResult: "0"),
                new TableExistsPrecondition(tableName: "person"),
                new ViewExistsPrecondition(viewName: "person_view"),
        ]
    }

    def "UniqueConstraintExistsPrecondition validate passes with only a tableName"() {
        expect: "constraintName and columnNames are optional; check() then matches any unique constraint on the table"
        !new UniqueConstraintExistsPrecondition(tableName: "person").validate(null).hasErrors()
        new UniqueConstraintExistsPrecondition().validate(null)
                .getErrorMessages().any { it.contains("tableName") }
    }

    def "SqlPrecondition validate allows empty expectedResult but not missing"() {
        expect:
        !new SqlPrecondition(sql: "select '' from dual", expectedResult: "").validate(null)
                .getErrorMessages().any { it.contains("expectedResult") }
        new SqlPrecondition(sql: "SELECT 1").validate(null)
                .getErrorMessages().any { it.contains("expectedResult") }
    }
}
