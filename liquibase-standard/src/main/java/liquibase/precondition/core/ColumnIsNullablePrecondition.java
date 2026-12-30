package liquibase.precondition.core;

import liquibase.changelog.ChangeSet;
import liquibase.changelog.DatabaseChangeLog;
import liquibase.changelog.visitor.ChangeExecListener;
import liquibase.database.Database;
import liquibase.database.core.MySQLDatabase;
import liquibase.database.core.OracleDatabase;
import liquibase.exception.DatabaseException;
import liquibase.exception.LiquibaseException;
import liquibase.exception.PreconditionErrorException;
import liquibase.exception.PreconditionFailedException;
import liquibase.exception.ValidationErrors;
import liquibase.exception.Warnings;
import liquibase.precondition.AbstractPrecondition;
import liquibase.snapshot.CachedRow;
import liquibase.snapshot.DatabaseSnapshot;
import liquibase.snapshot.JdbcDatabaseSnapshot;
import liquibase.snapshot.SnapshotControl;
import liquibase.snapshot.SnapshotGeneratorFactory;
import liquibase.structure.DatabaseObject;
import liquibase.structure.core.Column;
import liquibase.structure.core.Schema;
import lombok.Getter;
import lombok.Setter;

import java.sql.SQLException;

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
            column = findColumn(example, database, snapshotControl);
        } catch (LiquibaseException | SQLException e) {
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

    private static Column findColumn(Column example, Database database, SnapshotControl snapshotControl) throws LiquibaseException, SQLException {
        DatabaseSnapshot snapshot = SnapshotGeneratorFactory.getInstance().createSnapshot(new DatabaseObject[]{example}, database, snapshotControl);
        Column column = getColumn(snapshot, example);
        if (column == null && database instanceof MySQLDatabase && snapshot instanceof JdbcDatabaseSnapshot) {
            String actualName = findNameIgnoringCase((JdbcDatabaseSnapshot) snapshot, example, (MySQLDatabase) database);
            if (actualName != null) {
                example.setName(actualName);
                snapshot = SnapshotGeneratorFactory.getInstance().createSnapshot(new DatabaseObject[]{example}, database, snapshotControl);
                column = getColumn(snapshot, example);
            }
        }
        if (column != null && database instanceof OracleDatabase && snapshot instanceof JdbcDatabaseSnapshot
                && hasOnlyDisabledNotNullConstraints((JdbcDatabaseSnapshot) snapshot, column, (OracleDatabase) database)) {
            column.setNullable(true);
        }
        return column;
    }

    /**
     * The snapshot reports a column with a disabled not null constraint as not nullable, but Oracle accepts null values in it.
     */
    private static boolean hasOnlyDisabledNotNullConstraints(JdbcDatabaseSnapshot snapshot, Column column, OracleDatabase database) throws DatabaseException, SQLException {
        // NULLABLE is also Y for enabled constraints that are not validated, so the status of each constraint is needed
        if (!Boolean.FALSE.equals(column.isNullable()) || !Boolean.FALSE.equals(column.getValidateNullable())) {
            return false;
        }
        Schema schema = column.getSchema();
        for (CachedRow row : snapshot.getMetaDataFromCache().getNotNullConst(database.getJdbcCatalogName(schema), database.getJdbcSchemaName(schema), column.getRelation().getName())) {
            String searchCondition = row.getString("SEARCH_CONDITION");
            if (column.getName().equals(row.getString("COLUMN_NAME"))
                    && "ENABLED".equalsIgnoreCase(row.getString("STATUS"))
                    && searchCondition != null && searchCondition.trim().equalsIgnoreCase("\"" + column.getName() + "\" IS NOT NULL")) {
                return false;
            }
        }
        return true;
    }

    /**
     * A computed column never equals an example that is not computed, so look for both.
     */
    private static Column getColumn(DatabaseSnapshot snapshot, Column example) {
        Column column = snapshot.get(example);
        if (column == null) {
            example.setComputed(true);
            column = snapshot.get(example);
            example.setComputed(null);
        }
        return column;
    }

    /**
     * MySQL ignores the case of column names, but the snapshot compares them like table names,
     * which are case-sensitive on most servers.
     */
    private static String findNameIgnoringCase(JdbcDatabaseSnapshot snapshot, Column example, MySQLDatabase database) throws DatabaseException, SQLException {
        Schema schema = example.getSchema();
        for (CachedRow row : snapshot.getMetaDataFromCache().getColumns(database.getJdbcCatalogName(schema), database.getJdbcSchemaName(schema), example.getRelation().getName(), null)) {
            String name = row.getString("COLUMN_NAME");
            if (example.getName().equalsIgnoreCase(name)) {
                return name;
            }
        }
        return null;
    }

    @Override
    public String getName() {
        return "columnIsNullable";
    }
}
