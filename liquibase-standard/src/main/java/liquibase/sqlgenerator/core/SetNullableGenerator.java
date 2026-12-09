package liquibase.sqlgenerator.core;

import liquibase.Scope;
import liquibase.database.Database;
import liquibase.database.OfflineConnection;
import liquibase.database.core.*;
import liquibase.datatype.DataTypeFactory;
import liquibase.datatype.DatabaseDataType;
import liquibase.exception.DatabaseException;
import liquibase.exception.UnexpectedLiquibaseException;
import liquibase.exception.ValidationErrors;
import liquibase.exception.Warnings;
import liquibase.executor.ExecutorService;
import liquibase.snapshot.InvalidExampleException;
import liquibase.snapshot.SnapshotGeneratorFactory;
import liquibase.sql.Sql;
import liquibase.sql.UnparsedSql;
import liquibase.sqlgenerator.SqlGeneratorChain;
import liquibase.sqlgenerator.SqlGeneratorFactory;
import liquibase.statement.core.ReorganizeTableStatement;
import liquibase.statement.core.RawParameterizedSqlStatement;
import liquibase.statement.core.SetNullableStatement;
import liquibase.structure.core.Catalog;
import liquibase.structure.core.Column;
import liquibase.structure.core.DataType;
import liquibase.structure.core.Table;
import liquibase.util.StringUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class SetNullableGenerator extends AbstractSqlGenerator<SetNullableStatement> {

    @Override
    public boolean supports(SetNullableStatement statement, Database database) {
        try {
            if (database instanceof Db2zDatabase || (database instanceof DB2Database) && (database.getDatabaseMajorVersion() > 0 && database.getDatabaseMajorVersion() < 9)) {
                //"DB2 versions less than 9 or z/OS do not support modifying null constraints";
                return false;
            }
        } catch (DatabaseException ignore) {
            //cannot check
        }

        return !(database instanceof SQLiteDatabase);
    }

    @Override
    public ValidationErrors validate(SetNullableStatement setNullableStatement, Database database, SqlGeneratorChain sqlGeneratorChain) {
        ValidationErrors validationErrors = new ValidationErrors();

        validationErrors.checkRequiredField("tableName", setNullableStatement.getTableName());

        if (setNullableStatement.isNullable()) {
            if (database instanceof OracleDatabase) {
                if (setNullableStatement.getConstraintName() == null && setNullableStatement.getColumnName() == null) {
                    validationErrors.addError("Oracle requires either constraintName or columnName to be set");
                }
            } else {
                validationErrors.checkRequiredField("columnName", setNullableStatement.getColumnName());
            }
        } else {
            validationErrors.checkRequiredField("columnName", setNullableStatement.getColumnName());
        }

        return validationErrors;
    }

    @Override
    public Warnings warn(SetNullableStatement statement, Database database, SqlGeneratorChain sqlGeneratorChain) {
        Warnings warnings = super.warn(statement, database, sqlGeneratorChain);

        if (database instanceof MySQLDatabase) {
            ((MySQLDatabase) database).warnAboutAlterColumn("setNullable", warnings);
        }

        return warnings;
    }

    @Override
    public Sql[] generateSql(SetNullableStatement statement, Database database, SqlGeneratorChain sqlGeneratorChain) {
        String sql;

        String nullableString = statement.isNullable()?" NULL":" NOT NULL";

        if ((database instanceof OracleDatabase) && (statement.getConstraintName() != null)) {
            if (!statement.isNullable()) {
                nullableString += !statement.isValidate() ? " ENABLE NOVALIDATE " : "";
                sql = "ALTER TABLE " + database.escapeTableName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName()) + " MODIFY " + database.escapeColumnName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName(), statement.getColumnName()) + " CONSTRAINT " + statement.getConstraintName() + nullableString;
            } else {
                sql = "ALTER TABLE " + database.escapeTableName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName()) + " DROP CONSTRAINT " + statement.getConstraintName();
            }
        } else if ((database instanceof OracleDatabase) || (database instanceof SybaseDatabase) || (database
            instanceof SybaseASADatabase)) {
            nullableString += (database instanceof OracleDatabase)&&(!statement.isValidate()) ? " ENABLE NOVALIDATE " : "";
            sql = "ALTER TABLE " + database.escapeTableName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName()) + " MODIFY " + database.escapeColumnName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName(), statement.getColumnName()) + nullableString;
        } else if (database instanceof MSSQLDatabase) {
            sql = "ALTER TABLE " + database.escapeTableName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName()) + " ALTER COLUMN " + database.escapeColumnName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName(), statement.getColumnName()) + " " + getColumnDataType(statement, database) + nullableString;
        } else if (database instanceof MySQLDatabase) {
            sql = "ALTER TABLE " + database.escapeTableName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName()) + " MODIFY " + database.escapeColumnName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName(), statement.getColumnName()) + " " + getColumnDataType(statement, database) + nullableString;
        } else if (database instanceof DerbyDatabase) {
            sql = "ALTER TABLE " + database.escapeTableName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName()) + " ALTER COLUMN  " + database.escapeColumnName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName(), statement.getColumnName()) + nullableString;
        } else if ((database instanceof HsqlDatabase) || (database instanceof H2Database)) {
            sql = "ALTER TABLE " + database.escapeTableName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName()) + " ALTER COLUMN " + database.escapeColumnName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName(), statement.getColumnName()) + " SET"+nullableString;
        } else if (database instanceof InformixDatabase) {
            // Informix simply omits the null for nullables
            if (statement.isNullable()) {
                nullableString = "";
            }
            sql = "ALTER TABLE " + database.escapeTableName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName()) + " MODIFY (" + database.escapeColumnName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName(), statement.getColumnName()) + " " + getColumnDataType(statement, database) + nullableString + ")";
        } else {
            final String standardSqlStatement = "ALTER TABLE " + database.escapeTableName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName()) + " ALTER COLUMN  " + database.escapeColumnName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName(), statement.getColumnName()) + (statement.isNullable() ? " DROP NOT NULL" : " SET NOT NULL");

            if (database instanceof FirebirdDatabase) {
                try {
                    if (database.getDatabaseMajorVersion() <= 2) {
                        // For Firebird database prior to Firebird 3 the ALTER TABLE syntax is not working
                        // As a workaround we can modify the system table entry directly (see http://www.firebirdfaq.org/faq103/)
                        sql = "UPDATE RDB$RELATION_FIELDS SET RDB$NULL_FLAG = " + (statement.isNullable() ? "NULL" : "1") + " WHERE RDB$RELATION_NAME = '" + database.escapeTableName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName()) + "' AND RDB$FIELD_NAME = '" + database.escapeColumnName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName(), statement.getColumnName()) + "'";
                    } else {
                        sql = standardSqlStatement;
                    }
                } catch (DatabaseException ignored) {
                    //assume it's firebird 3+
                    sql = standardSqlStatement;
                }

            } else {
                sql = standardSqlStatement;
            }
        }

        List<Sql> returnList = new ArrayList<>();
        returnList.add(new UnparsedSql(sql, getAffectedColumn(statement)));

        if (database instanceof DB2Database) {
            Sql[] a = SqlGeneratorFactory.getInstance().generateSql(new ReorganizeTableStatement(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName()), database);
            if (a != null) {
                returnList.addAll(Arrays.asList(a));
            }
        }

        return returnList.toArray(EMPTY_SQL);
    }

    /**
     * Resolve an omitted type only when SQL is generated, not during changelog validation: an earlier
     * change may create or alter the column. Do not cache the result on the statement or change, since
     * the same changelog can be used against databases with different column definitions.
     */
    protected String getColumnDataType(SetNullableStatement statement, Database database) {
        if (StringUtil.trimToNull(statement.getColumnDataType()) != null) {
            return DataTypeFactory.getInstance().fromDescription(statement.getColumnDataType(), database)
                    .toDatabaseDataType(database).toString();
        }

        String message = "Cannot determine the existing data type of "
                + database.escapeTableName(statement.getCatalogName(), statement.getSchemaName(), statement.getTableName())
                + "." + statement.getColumnName() + ". Specify columnDataType explicitly, for example when generating "
                + "SQL offline or before the column exists.";
        if (database.getConnection() == null) {
            throw new UnexpectedLiquibaseException(message);
        }
        try {
            Column column = SnapshotGeneratorFactory.getInstance().createSnapshot(getAffectedColumn(statement), database);
            if (column == null || column.getType() == null || StringUtil.trimToNull(column.getType().getTypeName()) == null) {
                throw new UnexpectedLiquibaseException(message);
            }
            String typeName = column.getType().getTypeName().trim();
            if (database instanceof MSSQLDatabase && "xml".equalsIgnoreCase(typeName)) {
                // JDBC snapshots do not distinguish typed XML from untyped XML. Restating bare
                // XML would silently remove a schema collection binding during ALTER COLUMN.
                if (database.getConnection() instanceof OfflineConnection) {
                    throw new UnexpectedLiquibaseException(message);
                }
                String catalogName = StringUtil.trimToNull(statement.getCatalogName());
                if (catalogName == null) {
                    catalogName = database.getDefaultCatalogName();
                }
                String schemaName = StringUtil.trimToNull(statement.getSchemaName());
                if (schemaName == null) {
                    schemaName = database.getDefaultSchemaName();
                }
                MSSQLDatabase mssqlDatabase = (MSSQLDatabase) database;
                String prefix = catalogName == null ? "" : mssqlDatabase.quoteObject(catalogName, Catalog.class) + ".";
                String nativeType = Scope.getCurrentScope().getSingleton(ExecutorService.class)
                        .getExecutor("jdbc", database).queryForObject(new RawParameterizedSqlStatement(
                                "SELECT CASE WHEN c.xml_collection_id = 0 THEN 'xml' ELSE 'xml(' + "
                                        + "CASE WHEN c.is_xml_document = 1 THEN 'DOCUMENT ' ELSE 'CONTENT ' END + "
                                        + "QUOTENAME(xs.name) + '.' + QUOTENAME(x.name) + ')' END "
                                        + "FROM " + prefix + "sys.columns c "
                                        + "JOIN " + prefix + "sys.tables t ON t.object_id = c.object_id "
                                        + "JOIN " + prefix + "sys.schemas s ON s.schema_id = t.schema_id "
                                        + "LEFT JOIN " + prefix + "sys.xml_schema_collections x "
                                        + "ON x.xml_collection_id = c.xml_collection_id "
                                        + "LEFT JOIN " + prefix + "sys.schemas xs ON xs.schema_id = x.schema_id "
                                        + "WHERE s.name = ? AND t.name = ? AND c.name = ? AND c.system_type_id = 241",
                                schemaName, statement.getTableName(), statement.getColumnName()), String.class);
                if (StringUtil.trimToNull(nativeType) == null) {
                    throw new UnexpectedLiquibaseException(message);
                }
                return nativeType;
            }
            if (database instanceof MySQLDatabase) {
                // The snapshot reader can fall back to a bare name if fetching members fails.
                if ("enum".equalsIgnoreCase(typeName) || "set".equalsIgnoreCase(typeName)) {
                    throw new UnexpectedLiquibaseException(message);
                }
                // These snapshot types already contain their native members. Parsing them as generic
                // type parameters can truncate a member containing a quoted parenthesis or comma.
                if (typeName.matches("(?is)(enum|set)\\s*\\(.*\\)")) {
                    return typeName;
                }
                if (typeName.matches("(?i)bit(\\s*\\(.*\\))?")
                        || typeName.matches("(?i)time(\\s*\\(.*\\))?")
                        || typeName.matches("(?i)(geometry|point|linestring|polygon|multipoint|multilinestring|multipolygon|geometrycollection|geomcollection)")
                        || (!(database instanceof MariaDBDatabase)
                        && typeName.matches("(?i)tinyint(\\s*\\(.*\\))?(\\s+unsigned)?"))) {
                    // Connector/J can report both physical BIT(1) and TINYINT(1) as BIT(1).
                    // MariaDB snapshots can discard BIT widths because BIT is marked unmodifiable.
                    // Spatial subtypes such as POINT can be reported as the broader GEOMETRY type.
                    // TIME column sizes can be display widths rather than fractional precision.
                    // Neither rendering that snapshot verbatim nor BooleanType conversion is safe.
                    if (database.getConnection() instanceof OfflineConnection) {
                        throw new UnexpectedLiquibaseException(message);
                    }
                    String catalogName = StringUtil.trimToNull(statement.getCatalogName());
                    if (catalogName == null) {
                        catalogName = StringUtil.trimToNull(statement.getSchemaName());
                    }
                    if (catalogName == null) {
                        catalogName = database.getDefaultCatalogName();
                    }
                    String nativeType = Scope.getCurrentScope().getSingleton(ExecutorService.class)
                            .getExecutor("jdbc", database).queryForObject(new RawParameterizedSqlStatement(
                                    "SELECT COLUMN_TYPE FROM INFORMATION_SCHEMA.COLUMNS "
                                            + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? AND COLUMN_NAME = ?",
                                    catalogName, statement.getTableName(), statement.getColumnName()), String.class);
                    if (StringUtil.trimToNull(nativeType) == null) {
                        throw new UnexpectedLiquibaseException(message);
                    }
                    return nativeType;
                }
            }
            return renderNativeDataType(column.getType(), database);
        } catch (DatabaseException | InvalidExampleException e) {
            throw new UnexpectedLiquibaseException(message, e);
        }
    }

    private String renderNativeDataType(DataType type, Database database) {
        String name = type.getTypeName().trim();
        if (database instanceof InformixDatabase
                && (name.contains("(") || name.matches("(?is)(datetime|interval)\\s+.*"))) {
            // Qualified native definitions already contain their length/precision information.
            return name;
        }
        if (database instanceof MSSQLDatabase && name.contains(".")) {
            // A qualified snapshot type is an alias/CLR type, not a parameterized built-in.
            return database.escapeDataTypeName(name);
        }
        boolean unsigned = name.toLowerCase(Locale.US).endsWith(" unsigned");
        if (unsigned) {
            name = name.substring(0, name.length() - " unsigned".length());
        }

        List<Object> parameters = new ArrayList<>();
        int maxParameters = getNativeDataTypeMaxParameters(name, database);
        if (!database.dataTypeIsNotModifiable(name) && maxParameters > 0 && type.getColumnSize() != null) {
            Object size = type.getColumnSize();
            if (database instanceof MSSQLDatabase
                    && (("nvarchar".equalsIgnoreCase(name)
                    && (type.getColumnSize() == -1 || type.getColumnSize() > 4000))
                    || (("varchar".equalsIgnoreCase(name) || "varbinary".equalsIgnoreCase(name))
                    && (type.getColumnSize() == -1 || type.getColumnSize() > 8000)))) {
                size = "MAX";
            }
            parameters.add(size);
            if (maxParameters > 1 && type.getDecimalDigits() != null) {
                parameters.add(type.getDecimalDigits());
            }
        }

        // Native snapshot names must not pass through logical type aliases (e.g. ntext -> clob).
        String nativeName = database instanceof MSSQLDatabase
                ? database.escapeDataTypeName(name) : name.toUpperCase(Locale.US);
        DatabaseDataType nativeType = new DatabaseDataType(nativeName, parameters.toArray());
        if (unsigned) {
            nativeType.addAdditionalInformation("UNSIGNED");
        }
        return nativeType.toString();
    }

    private int getNativeDataTypeMaxParameters(String name, Database database) {
        if (database instanceof MySQLDatabase) {
            // JDBC COLUMN_SIZE can be a display length (e.g. DATE=10 or TEXT=65535),
            // not a legal SQL parameter. MySQL's generic database limit is not type-specific.
            switch (name.toLowerCase(Locale.US)) {
                case "decimal":
                case "dec":
                case "numeric":
                case "fixed":
                case "float":
                case "double":
                case "double precision":
                case "real":
                    return 2;
                case "char":
                case "varchar":
                case "binary":
                case "varbinary":
                case "bit":
                case "tinyint":
                case "smallint":
                case "mediumint":
                case "int":
                case "integer":
                case "bigint":
                case "datetime":
                case "timestamp":
                    return 1;
                default:
                    return 0;
            }
        }
        if (database instanceof InformixDatabase) {
            // JDBC integer precisions and DATE display sizes are not legal SQL parameters.
            switch (name.toLowerCase(Locale.US)) {
                case "smallint":
                case "int":
                case "integer":
                case "int8":
                case "bigint":
                case "date":
                    return 0;
                default:
                    break;
            }
        }
        return database.getDataTypeMaxParameters(name);
    }

    protected Column getAffectedColumn(SetNullableStatement statement) {
        return new Column().setName(statement.getColumnName()).setRelation(new Table().setName(statement.getTableName()).setSchema(statement.getCatalogName(), statement.getSchemaName()));
    }
}
