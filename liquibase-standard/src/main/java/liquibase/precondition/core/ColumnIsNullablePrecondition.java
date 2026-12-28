package liquibase.precondition.core;

import liquibase.changelog.ChangeSet;
import liquibase.changelog.DatabaseChangeLog;
import liquibase.changelog.visitor.ChangeExecListener;
import liquibase.database.Database;
import liquibase.exception.DatabaseException;
import liquibase.exception.LiquibaseException;
import liquibase.exception.PreconditionErrorException;
import liquibase.exception.PreconditionFailedException;
import liquibase.exception.ValidationErrors;
import liquibase.exception.Warnings;
import liquibase.precondition.AbstractPrecondition;
import liquibase.snapshot.SnapshotControl;
import liquibase.snapshot.SnapshotGeneratorFactory;
import liquibase.structure.core.Column;
import lombok.Getter;
import lombok.Setter;

/**
 * Checks that a column exists and accepts null values.
 */
@Getter
@Setter
public class ColumnIsNullablePrecondition extends AbstractPrecondition {

    private String catalogName;
    private String schemaName;
    private String tableName;
    private String columnName;

    @Override
    public String getSerializedObjectNamespace() {
        return STANDARD_CHANGELOG_NAMESPACE;
    }

    @Override
    public Warnings warn(Database database) {
        return new Warnings();
    }

    @Override
    public ValidationErrors validate(Database database) {
        ValidationErrors validationErrors = new ValidationErrors(this);
        validationErrors.checkRequiredField("tableName", getTableName());
        validationErrors.checkRequiredField("columnName", getColumnName());
        return validationErrors;
    }

    @Override
    public void check(Database database, DatabaseChangeLog changeLog, ChangeSet changeSet, ChangeExecListener changeExecListener)
            throws PreconditionFailedException, PreconditionErrorException {
        Column column;
        try {
            Column example = ColumnExistsPrecondition.snapshotExample(database, getCatalogName(), getSchemaName(), getTableName(), getColumnName());
            SnapshotControl snapshotControl = new SnapshotControl(database, false, Column.class);
            snapshotControl.setWarnIfObjectNotFound(false);
            column = SnapshotGeneratorFactory.getInstance().createSnapshot(example, database, snapshotControl);
        } catch (LiquibaseException e) {
            throw new PreconditionErrorException(e, changeLog, this);
        }

        String name = getTableName() + "." + getColumnName();
        if (column == null) {
            throw new PreconditionFailedException("Column '" + name + "' does not exist", changeLog, this);
        }
        if (column.isNullable() == null) {
            throw new PreconditionErrorException(new DatabaseException("Cannot determine whether column '" + name + "' is nullable"), changeLog, this);
        }
        if (!column.isNullable()) {
            throw new PreconditionFailedException("Column '" + name + "' is not nullable", changeLog, this);
        }
    }

    @Override
    public String getName() {
        return "columnIsNullable";
    }
}
