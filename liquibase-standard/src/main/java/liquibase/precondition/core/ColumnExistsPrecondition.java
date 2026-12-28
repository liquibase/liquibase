package liquibase.precondition.core;

import liquibase.changelog.ChangeSet;
import liquibase.changelog.DatabaseChangeLog;
import liquibase.changelog.visitor.ChangeExecListener;
import liquibase.database.Database;
import liquibase.database.core.AbstractPostgresDatabase;
import liquibase.database.core.FirebirdDatabase;
import liquibase.database.core.H2Database;
import liquibase.database.jvm.JdbcConnection;
import liquibase.exception.*;
import liquibase.precondition.AbstractPrecondition;
import liquibase.snapshot.SnapshotGeneratorFactory;
import liquibase.structure.core.Column;
import liquibase.structure.core.Schema;
import liquibase.structure.core.Table;
import liquibase.util.JdbcUtil;
import liquibase.util.StringUtil;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static java.lang.String.format;

public class ColumnExistsPrecondition extends AbstractPrecondition {
    private String catalogName;
    private String schemaName;
    private String tableName;
    private String columnName;

    @Override
    public String getSerializedObjectNamespace() {
        return STANDARD_CHANGELOG_NAMESPACE;
    }

    public String getCatalogName() {
        return catalogName;
    }

    public void setCatalogName(String catalogName) {
        this.catalogName = catalogName;
    }

    public String getSchemaName() {
        return schemaName;
    }

    public void setSchemaName(String schemaName) {
        this.schemaName = schemaName;
    }

    public String getTableName() {
        return tableName;
    }

    public void setTableName(String tableName) {
        this.tableName = tableName;
    }

    public String getColumnName() {
        return columnName;
    }

    public void setColumnName(String columnName) {
        this.columnName = columnName;
    }

    @Override
    public Warnings warn(Database database) {
        return new Warnings();
    }

    @Override
    public ValidationErrors validate(Database database) {
        return new ValidationErrors();
    }

    @Override
    public void check(Database database, DatabaseChangeLog changeLog, ChangeSet changeSet, ChangeExecListener changeExecListener)
            throws PreconditionFailedException, PreconditionErrorException {
		if (canCheckFast(database)) {
			checkFast(database, changeLog);

        } else {
            checkUsingSnapshot(database, changeLog);
        }
    }

    private void checkUsingSnapshot(Database database, DatabaseChangeLog changeLog) throws PreconditionFailedException, PreconditionErrorException {
        Column example = snapshotExample(database, getCatalogName(), getSchemaName(), getTableName(), getColumnName());

        try {
            if (!SnapshotGeneratorFactory.getInstance().hasIgnoreNested(example, database)) {
                throw new PreconditionFailedException("Column '" + database.escapeColumnName(catalogName, schemaName, getTableName(), getColumnName()) + "' does not exist", changeLog, this);
            }
        } catch (LiquibaseException e) {
            throw new PreconditionErrorException(e, changeLog, this);
        }
    }

    /**
     * Creates the example used to look a column up in a snapshot.
     */
    static Column snapshotExample(Database database, String catalogName, String schemaName, String tableName, String columnName) {
        Column example = new Column();
        if (StringUtil.trimToNull(tableName) != null) {
            if (schemaName == null) {
                schemaName = database.getDefaultSchemaName();
            }
            example.setRelation(new Table().setName(database.correctObjectName(tableName, Table.class)).setSchema(new Schema(catalogForSnapshot(database, catalogName), schemaName)));
        }
        example.setName(database.correctObjectName(columnName, Column.class));
        return example;
    }

    private boolean canCheckFast(Database database) {
        if (getCatalogName() != null && !fastCheckIgnoresCatalog(database)) {
            return false;
        }

        if (database.getConnection() == null || !(database.getConnection() instanceof JdbcConnection))
            return false;

        if (getColumnName() == null)
            return false;

        if (!getColumnName().matches("(?i)[a-z][a-z_0-9]*"))
            return false;

        return (getSchemaName() != null) || (database.getDefaultSchemaName() != null);
    }

    /**
     * The fast check selects {@code schema.table} and does not qualify a catalog.
     * H2's JDBC catalog is the database name, so a changelog catalogName (often the
     * same value as schemaName) must not force the snapshot lookup that misses the column.
     */
    private boolean fastCheckIgnoresCatalog(Database database) {
        return database instanceof H2Database;
    }

    /**
     * H2's JDBC catalog is the database name. A changelog catalog that does not match
     * it is not a different database on this connection, and using it as the snapshot
     * catalog makes an existing column look absent.
     * <p>
     * Compare with the JDBC catalog, not {@link Database#getDefaultCatalogName()}.
     * That setting is often the schema name. Passing it, or passing null (which the
     * snapshot replaces with the configured default), makes the column look absent.
     * Use the JDBC catalog instead.
     */
    private static String catalogForSnapshot(Database database, String catalogName) {
        if (!(database instanceof H2Database) || catalogName == null) {
            return catalogName;
        }
        String connectionCatalog = jdbcCatalog(database);
        if (connectionCatalog != null && !connectionCatalog.equalsIgnoreCase(catalogName)) {
            // Null would be replaced with the configured default catalog, which is
            // often the schema name and makes the column look absent.
            return connectionCatalog;
        }
        return catalogName;
    }

    private static String jdbcCatalog(Database database) {
        if (database.getConnection() == null) {
            return null;
        }
        try {
            return database.getConnection().getCatalog();
        } catch (DatabaseException e) {
            return null;
        }
    }

    private void checkFast(Database database, DatabaseChangeLog changeLog)
            throws PreconditionFailedException, PreconditionErrorException {

        try {
            String schemaName = getSchemaName();
            if (schemaName == null) {
                schemaName = database.getDefaultSchemaName();
            }
            String tableName = getTableName();
            String columnName = getColumnName();

            if (database instanceof AbstractPostgresDatabase) {
                makeSureColumnExistsInPostgres(database, changeLog, schemaName, tableName, columnName);
            } else {
                makeSureColumnExistsInOtherDBs(database, changeLog, schemaName, tableName, columnName);
            }

        } catch (DatabaseException e) {
            throw new PreconditionErrorException(e, changeLog, this);
        }
    }

    private void makeSureColumnExistsInOtherDBs(Database database, DatabaseChangeLog changeLog, String schemaName, String tableName, String columnName) throws PreconditionFailedException {
        String sql;
        if (database instanceof FirebirdDatabase) {
            sql = format("select t.%s from %s t where 0=1",
                    database.escapeColumnNameList(columnName),
                    database.escapeObjectName(tableName, Table.class));
        } else {
            sql = format("select t.%s from %s.%s t where 0=1",
                    database.escapeColumnNameList(columnName),
                    database.escapeObjectName(schemaName, Schema.class),
                    database.escapeObjectName(tableName, Table.class));
        }

        try (PreparedStatement statement2 = ((JdbcConnection) database.getConnection()).prepareStatement(sql);
             ResultSet rs = statement2.executeQuery()
        ){
            // column exists
        } catch (SQLException | DatabaseException e) {
            // column or table does not exist
            throw new PreconditionFailedException(format(
                    "Column %s.%s.%s does not exist", schemaName,
                    tableName, columnName), changeLog, this, e);
        }
    }

    private void makeSureColumnExistsInPostgres(Database database, DatabaseChangeLog changeLog, String schemaName, String tableName, String columnName) throws PreconditionFailedException, PreconditionErrorException, DatabaseException {
        String sql = "SELECT 1 FROM pg_attribute a WHERE EXISTS (SELECT 1 FROM pg_class JOIN pg_catalog.pg_namespace ns ON ns.oid = pg_class.relnamespace WHERE lower(ns.nspname) = ? AND lower(relname) = lower(?) AND pg_class.oid = a.attrelid) AND lower(a.attname) = lower(?);";
        try (PreparedStatement statement = ((JdbcConnection) database.getConnection())
                    .prepareStatement(sql)){
            statement.setString(1, schemaName.toLowerCase());
            statement.setString(2, tableName);
            statement.setString(3, columnName);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return;
                } else {
                    // column or table does not exist
                    throw new PreconditionFailedException(format("Column %s.%s.%s does not exist", schemaName, tableName, columnName), changeLog, this);
                }
            }
        } catch (SQLException e) {
            throw new PreconditionErrorException(e, changeLog, this);
        }
    }

    @Override
    public String getName() {
        return "columnExists";
    }
}
