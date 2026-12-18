package liquibase.database.core;

import liquibase.GlobalConfiguration;
import liquibase.Scope;
import liquibase.database.Database;
import liquibase.database.OfflineConnection;
import liquibase.exception.DatabaseException;
import liquibase.executor.Executor;
import liquibase.executor.ExecutorService;
import liquibase.statement.core.RawParameterizedSqlStatement;
import liquibase.structure.core.Schema;
import liquibase.util.StringUtil;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;

import java.sql.SQLException;

public class DatabaseUtils {
    private static final int H2_SCHEMA_NOT_FOUND_ERROR_CODE = 90079;

    /**
     * Executes RawParameterizedSqlStatement particular to each database engine to set the default schema for the given Database
     *
     * @param defaultCatalogName Catalog name and schema name are similar concepts.
     *                           Used if defaultCatalogName is null.
     * @param defaultSchemaName  Catalog name and schema name are similar concepts.
     *                           Catalog is used with Oracle, DB2 and MySQL, and takes
     *                           precedence over the schema name.
     * @param database           Which Database object is affected by the initialization.
     * @throws DatabaseException
     */
    public static void initializeDatabase(String defaultCatalogName, String defaultSchemaName, Database database)
            throws DatabaseException {
        if (((defaultCatalogName != null) || (defaultSchemaName != null)) && !(database.getConnection() instanceof
                OfflineConnection)) {
            final Executor executor = Scope.getCurrentScope().getSingleton(ExecutorService.class).getExecutor("jdbc", database);

            if (database instanceof OracleDatabase) {
                String schema = defaultCatalogName;
                if (schema == null) {
                    schema = defaultSchemaName;
                }
                executor.execute(
                        new RawParameterizedSqlStatement(String.format("ALTER SESSION SET CURRENT_SCHEMA=%s", database.escapeObjectName(schema, Schema.class))));
            } else if (database instanceof H2Database && defaultSchemaName != null) {
                try {
                    // Let H2 resolve the identifier according to its case-folding settings.
                    executor.execute(new RawParameterizedSqlStatement(String.format("SET SCHEMA %s",
                            database.escapeObjectName(defaultSchemaName, Schema.class))));
                } catch (DatabaseException e) {
                    // A changelog may create the default schema, so leave the connection schema unchanged if it is absent.
                    Throwable cause = ExceptionUtils.getRootCause(e);
                    if (!(cause instanceof SQLException) || ((SQLException) cause).getErrorCode() != H2_SCHEMA_NOT_FOUND_ERROR_CODE) {
                        throw e;
                    }
                }
            } else if (database instanceof PostgresDatabase pgDataBase && defaultSchemaName != null) {
                String searchPath = executor.queryForObject(new RawParameterizedSqlStatement("SHOW SEARCH_PATH"), String.class);

                if (!searchPath.equals(defaultCatalogName) && !searchPath.equals(defaultSchemaName) && !searchPath.equals("\"" + defaultSchemaName + "\"") && !searchPath.startsWith(defaultSchemaName + ",") && !searchPath.startsWith("\"" + defaultSchemaName + "\",")) {
                    //
                    // Escape the default schema name if preserve schema case is set or if the schema name contains an @ symbol
                    //
                    String finalSearchPath;
                    if (Boolean.TRUE.equals(GlobalConfiguration.PRESERVE_SCHEMA_CASE.getCurrentValue()) || defaultSchemaName.contains("@")) {
                        finalSearchPath = pgDataBase.quoteObject(defaultSchemaName, Schema.class);
                    } else {
                        finalSearchPath = defaultSchemaName;
                    }

                    String quotedSearchPath = null;
                    if (StringUtils.isNotEmpty(searchPath)) {
                        //If existing search path entries are not quoted, quote them. Some databases do not show them as quoted even though they need to be (like $user or case sensitive schemas)
                        quotedSearchPath = StringUtil.join(StringUtil.splitAndTrim(searchPath, ","), ",", (StringUtil.StringUtilFormatter<String>) obj -> {
                            if (obj.startsWith("\"")) {
                                return obj;
                            }
                            return pgDataBase.quoteObject(obj, Schema.class);
                        });
                        finalSearchPath += ", " + quotedSearchPath;
                    }

                    if (isInTransaction(database)) {
                        executor.execute(new RawParameterizedSqlStatement(String.format("SET LOCAL SEARCH_PATH TO %s", finalSearchPath)));
                    } else {
                        if (quotedSearchPath != null) {
                            pgDataBase.saveSearchPath(quotedSearchPath);
                        }
                        executor.execute(new RawParameterizedSqlStatement(String.format("SET SEARCH_PATH TO %s", finalSearchPath)));
                    }
                }

            } else if (database instanceof AbstractDb2Database) {
                String schema = defaultCatalogName;
                if (schema == null) {
                    schema = defaultSchemaName;
                }
                executor.execute(new RawParameterizedSqlStatement(String.format("SET CURRENT SCHEMA %s", schema)));
            } else if (database instanceof MySQLDatabase) {
                String schema = defaultCatalogName;
                if (schema == null) {
                    schema = defaultSchemaName;
                }
                executor.execute(new RawParameterizedSqlStatement(String.format("USE %s", schema)));
            } else if (database instanceof MSSQLDatabase) {
                defaultCatalogName = StringUtils.trimToNull(defaultCatalogName);
                if (defaultCatalogName != null) {
                    executor.execute(new RawParameterizedSqlStatement(String.format("USE %s", defaultCatalogName)));
                }
            }
        }
    }

    private static boolean isInTransaction(Database database) {
        try {
            return !database.isAutoCommit();
        } catch (DatabaseException e) {
            return true;
        }
    }

    /**
     * Build a string containing the catalog and schema, separated by a period, if they are not empty.
     * @return the built string, or an empty string if both catalog and schema are empty
     */
    public static String buildCatalogAndSchemaString(String catalog, String schema) {
        String info = "";
        if (StringUtils.isNotEmpty(catalog)) {
            info += catalog;
        }
        if (StringUtils.isNotEmpty(schema)) {
            if (!info.endsWith(".")) {
                info += ".";
            }
            info += schema;
        }
        return info;
    }

}
