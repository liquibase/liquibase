package liquibase.datatype.core;

import liquibase.Scope;
import liquibase.change.core.LoadDataChange;
import java.util.Locale;

import liquibase.GlobalConfiguration;
import liquibase.database.Database;
import liquibase.database.core.*;
import liquibase.datatype.DataTypeInfo;
import liquibase.datatype.DatabaseDataType;
import liquibase.datatype.LiquibaseDataType;
import liquibase.util.StringUtil;
import liquibase.util.grammar.ParseException;

/**
 * Data type support for TIMESTAMP data types in various DBMS. All DBMS are at least expected to support the
 * year, month, day, hour, minute and second parts. Optionally, fractional seconds and time zone information can be
 * specified as well.
 */
@DataTypeInfo(name = "timestamp", aliases = {"java.sql.Types.TIMESTAMP", "java.sql.Types.TIMESTAMP_WITH_TIMEZONE", "java.sql.Timestamp", "timestamptz"}, minParameters = 0, maxParameters = 1, priority = LiquibaseDataType.PRIORITY_DEFAULT)
public class TimestampType extends DateTimeType {

    /**
     * Returns a DBMS-specific String representation of this TimestampType for use in SQL statements.
     * @param database the database for which the String must be generated
     * @return a String with the DBMS-specific type specification
     */
    @Override
    public DatabaseDataType toDatabaseDataType(Database database) {
        String originalDefinition = StringUtil.trimToEmpty(getRawDefinition());
        // Quoted identifiers (e.g. "timestamptz" from a snapshot) must not hide aliases.
        String checkDefinition = originalDefinition.replaceFirst("^[\\[\"`']+", "").replaceFirst("[\\]\"`']+$", "");
        // Databases with a dedicated clamp below (MySQL, DB2) keep it; all others keep the
        // historical precision error.
        if (getParameters().length > 0 && !(database instanceof MySQLDatabase) && !(database instanceof DB2Database)) {
            Integer desiredLength = null;
            try {
                // A two-parameter PostgreSQL definition carries the precision in the second parameter
                int precisionIndex = ((database instanceof AbstractPostgresDatabase) && (getParameters().length == 2)) ? 1 : 0;
                desiredLength = Integer.parseInt(String.valueOf(getParameters()[precisionIndex]));
            } catch (NumberFormatException e) {
                // That is ok, we won't touch the parameter in this case.
            }
            if (desiredLength != null) {
                int maxFractionalDigits = database.getMaxFractionalDigitsForTimestamp();
                if (maxFractionalDigits < desiredLength) {
                    throw new liquibase.exception.DatabaseIncapableOfOperation(
                            String.format("Using a TIMESTAMP data type with a fractional precision of %d", desiredLength),
                            String.format("A timestamp datatype with %d fractional digits was requested, but %s only supports %d digits.",
                                    desiredLength, database.getDatabaseProductName(), maxFractionalDigits),
                            database);
                }
            }
        }
        if (database instanceof MySQLDatabase) {
            // MySQL uses plain TIMESTAMP which automatically converts to/from UTC
            // All timestamp types (with or without timezone) map to TIMESTAMP
            String lowerDef = checkDefinition.toLowerCase(Locale.US);

            if (isNativeMySqlTimestampDefinitionWithColumnAttributes(lowerDef)) {
                int maxFractionalDigits = database.getMaxFractionalDigitsForTimestamp();
                return new DatabaseDataType(clampMySqlNativeTimestampDefinition(originalDefinition, maxFractionalDigits));
            }

            if (lowerDef.startsWith("java.sql.types.timestamp_with_timezone")
                    || lowerDef.startsWith("java.sql.types.timestamp")
                    || lowerDef.startsWith("java.sql.timestamp")
                    || lowerDef.startsWith("timestamptz")
                    || lowerDef.startsWith("timestamp with time zone")
                    || lowerDef.startsWith("timestamp with timezone")
                    || lowerDef.startsWith("timestamp")) {
                // Return TIMESTAMP with parameters if present, clamped to the MySQL maximum
                Object[] parameters = getParameters();
                if (parameters.length > 0 && parameters[0].toString().matches("[+-]?\\d+")) {
                    int maxFractionalDigits = database.getMaxFractionalDigitsForTimestamp();
                    int precision = Integer.parseInt(parameters[0].toString());
                    if (maxFractionalDigits == 0) {
                        Scope.getCurrentScope().getLog(getClass()).warning(
                                "MySQL does not support a timestamp precision of '" + precision
                                        + "' - removing the precision");
                        parameters = new Object[0];
                    } else if (precision > maxFractionalDigits) {
                        Scope.getCurrentScope().getLog(getClass()).warning(
                                "MySQL does not support a timestamp precision of '" + precision
                                        + "' - resetting to the maximum of '" + maxFractionalDigits + "'");
                        parameters = new Object[]{maxFractionalDigits};
                    }
                }
                return new DatabaseDataType("timestamp", parameters);
            }

            // For other definitions with spaces or parentheses, preserve them as-is
            if (originalDefinition.contains(" ") || originalDefinition.contains("(")) {
                return new DatabaseDataType(getRawDefinition());
            }

            return super.toDatabaseDataType(database);
        }
        if (database instanceof MSSQLDatabase) {
            if (!Boolean.TRUE.equals(GlobalConfiguration.CONVERT_DATA_TYPES.getCurrentValue())
                    && checkDefinition.toLowerCase(Locale.US).startsWith("timestamp")) {
                return new DatabaseDataType(database.escapeDataTypeName("timestamp"));
            }
            Object[] parameters = getParameters();
            if (parameters.length >= 1 && parameters[0].toString().matches("[+-]?\\d+")) {
                final int paramValue = Integer.parseInt(parameters[0].toString());
                // If the scale for datetime2 is the database default anyway, omit it.
                // If the scale is 8, omit it since it's not a valid value for datetime2
                if (paramValue > 7 || paramValue == (database.getDefaultScaleForNativeDataType("datetime2"))) {
                    parameters = new Object[0];

                }

            }
            return new DatabaseDataType(database.escapeDataTypeName("datetime2"), parameters);
        }
        if (database instanceof SybaseDatabase) {
            return new DatabaseDataType(database.escapeDataTypeName("datetime"));
        }
        if (database instanceof AbstractDb2Database) {
            Object[] parameters = getParameters();
            if ((parameters != null) && (parameters.length > 1)) {
                parameters = new Object[] {parameters[1]};
            }
            if ((parameters != null) && (parameters.length > 0) && parameters[0].toString().matches("[+-]?\\d+")) {
                int maxFractionalDigits = database.getMaxFractionalDigitsForTimestamp();
                int precision = Integer.parseInt(parameters[0].toString());
                if (precision > maxFractionalDigits) {
                    Scope.getCurrentScope().getLog(getClass()).warning(
                            "DB2 does not support a timestamp precision of '" + precision
                                    + "' - resetting to the maximum of '" + maxFractionalDigits + "'");
                    parameters = new Object[]{maxFractionalDigits};
                }
            }
            return new DatabaseDataType(database.escapeDataTypeName("timestamp"), parameters);
        }

        /*
         * From here on, we assume that we have a SQL standard compliant database that supports the
         * TIMESTAMP[(p)] [WITH TIME ZONE|WITHOUT TIME ZONE] syntax. p is the number of fractional digits,
         * i.e. if "2017-06-02 23:59:45.123456" is supported by the DBMS, p would be 6.
         */

        // Check if this is a timezone-aware timestamp specification
        String lowerDef = checkDefinition.toLowerCase(Locale.US);
        boolean isTimezoneAware = lowerDef.startsWith("java.sql.types.timestamp_with_timezone")
                || lowerDef.startsWith("timestamptz")
                || lowerDef.contains(" with time zone")
                || lowerDef.contains(" with timezone");

        DatabaseDataType type;
        if (getParameters().length > 0 && !(database instanceof SybaseASADatabase)) {
            int fractionalDigits = 0;
            Object[] parameters = getParameters();
            // A two-parameter PostgreSQL definition carries the precision in the second parameter,
            // mirroring DateTimeType
            int precisionIndex = ((database instanceof AbstractPostgresDatabase) && (parameters.length == 2)) ? 1 : 0;
            String fractionalDigitsInput = parameters[precisionIndex].toString();
            try {
                fractionalDigits = Integer.parseInt(fractionalDigitsInput);
            } catch (NumberFormatException e) {
                throw new RuntimeException(
                    new ParseException(String.format("A timestamp with '%s' fractional digits was requested, but '%s' does not " +
                        "seem to be an integer.", fractionalDigitsInput, fractionalDigitsInput))
                );
            }
            int maxFractionalDigits = database.getMaxFractionalDigitsForTimestamp();
            if (maxFractionalDigits < fractionalDigits) {
                Scope.getCurrentScope().getLog(getClass()).warning(String.format(
                        "A timestamp datatype with %d fractional digits was requested, but the DBMS %s only supports " +
                                "%d digits. Because of this, the number of digits was reduced to %d.",
                        fractionalDigits, database.getDatabaseProductName(), maxFractionalDigits, maxFractionalDigits)
                );
                fractionalDigits = maxFractionalDigits;
            }
            type = new DatabaseDataType("TIMESTAMP", fractionalDigits);
        } else {
            type = new DatabaseDataType("TIMESTAMP");
        }

        if (isTimezoneAware
            && (database instanceof AbstractPostgresDatabase
            || database instanceof OracleDatabase
            || database instanceof H2Database
            || database instanceof HsqlDatabase
            || database instanceof SybaseASADatabase)) {

            type.addAdditionalInformation("WITH TIME ZONE");

            return type;
        }



        if (getAdditionalInformation() != null
                && (database instanceof AbstractPostgresDatabase
                || database instanceof OracleDatabase
                || database instanceof H2Database
                || database instanceof HsqlDatabase
                || database instanceof SybaseASADatabase)) {
            String additionalInformation = this.getAdditionalInformation();

            if (additionalInformation != null) {
                String additionInformation = additionalInformation.toUpperCase(Locale.US);
                // Normalize "TIMEZONE" to "TIME ZONE" for databases that require it
                if ((database instanceof AbstractPostgresDatabase || database instanceof H2Database || database instanceof SybaseASADatabase || database instanceof OracleDatabase)
                        && additionInformation.contains("TIMEZONE")) {
                    additionalInformation = additionInformation.replace("TIMEZONE", "TIME ZONE");
                }

                // CORE-3229 Oracle 11g doesn't support WITHOUT clause in TIMESTAMP data type
                if ((database instanceof OracleDatabase) && additionInformation.startsWith("WITHOUT")) {
                    // https://docs.oracle.com/cd/B19306_01/server.102/b14225/ch4datetime.htm#sthref389
                    additionalInformation = null;
                }

                if ((database instanceof H2Database) && additionInformation.startsWith("WITHOUT")) {
                    // http://www.h2database.com/html/datatypes.html
                    additionalInformation = null;
                }

                if ((database instanceof SybaseASADatabase) && additionInformation.startsWith("WITHOUT")) {
                    // https://help.sap.com/docs/SAP_SQL_Anywhere/93079d4ba8e44920ae63ffb4def91f5b/81fe3e6b6ce2101487d8acce02f6aba5.html
                    additionalInformation = null;
                }
            }

            type.addAdditionalInformation(additionalInformation);
            return type;
        }

        // If we created a type with parameters for databases that don't need additional timezone info, return it
        // PostgreSQL needs "WITHOUT TIME ZONE" to be added by the parent class
        // Firebird doesn't support TIMESTAMP(precision) syntax, so let it fall through to super
        if (getParameters().length > 0
                && !(database instanceof SybaseASADatabase)
                && !(database instanceof FirebirdDatabase)) {
            if (database instanceof AbstractPostgresDatabase) {
                // PostgreSQL needs an explicit time zone clause; forward the clamped precision
                // instead of letting DateTimeType re-read the original parameter.
                type.addAdditionalInformation("WITHOUT TIME ZONE");
            }
            return type;
        }

        return super.toDatabaseDataType(database);
    }

    private String clampMySqlNativeTimestampDefinition(String definition, int maxFractionalDigits) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("(?i)^(timestamp)\\s*\\(\\s*([+-]?\\d+)\\s*\\)(.*)$")
                .matcher(definition);
        if (!matcher.matches()) {
            return definition;
        }
        int precision = Integer.parseInt(matcher.group(2));
        if (precision <= maxFractionalDigits) {
            return definition;
        }
        Scope.getCurrentScope().getLog(getClass()).warning(
                "MySQL does not support a timestamp precision of '" + precision
                        + "' - resetting to the maximum of '" + maxFractionalDigits + "'");
        String attributes = matcher.group(3);

        if (maxFractionalDigits == 0) {
            return matcher.group(1) + clampCurrentTimestampPrecision(attributes, maxFractionalDigits);
        }
        return matcher.group(1) + "(" + maxFractionalDigits + ")" + clampCurrentTimestampPrecision(attributes, maxFractionalDigits);
    }

    /**
     * Rewrites {@code CURRENT_TIMESTAMP(p)} in DEFAULT and ON UPDATE attributes to the given maximum
     * precision, leaving quoted string literals (e.g. COMMENT text) untouched.
     */
    private String clampCurrentTimestampPrecision(String attributes, int maxFractionalDigits) {
        String functionReplacement = maxFractionalDigits == 0
                ? "CURRENT_TIMESTAMP"
                : "CURRENT_TIMESTAMP(" + maxFractionalDigits + ")";
        java.util.regex.Pattern functionPattern = java.util.regex.Pattern
                .compile("(?i)(DEFAULT|ON\\s+UPDATE)(\\s+)CURRENT_TIMESTAMP\\s*\\(\\s*\\d+\\s*\\)");
        // single-quoted strings (with '' escapes) and double-quoted strings must not be rewritten
        java.util.regex.Matcher quoted = java.util.regex.Pattern
                .compile("'([^']|'')*'|\"([^\"]|\"\")*\"")
                .matcher(attributes);
        StringBuilder result = new StringBuilder();
        int position = 0;
        while (quoted.find()) {
            result.append(replaceTimestampFunctions(attributes.substring(position, quoted.start()),
                    functionPattern, functionReplacement));
            result.append(quoted.group());
            position = quoted.end();
        }
        result.append(replaceTimestampFunctions(attributes.substring(position), functionPattern, functionReplacement));
        return result.toString();
    }

    private String replaceTimestampFunctions(String text, java.util.regex.Pattern functionPattern, String functionReplacement) {
        java.util.regex.Matcher timestampFunction = functionPattern.matcher(text);
        StringBuffer normalized = new StringBuffer();
        while (timestampFunction.find()) {
            String replacement = timestampFunction.group(1) + timestampFunction.group(2) + functionReplacement;
            timestampFunction.appendReplacement(normalized, java.util.regex.Matcher.quoteReplacement(replacement));
        }
        timestampFunction.appendTail(normalized);
        return normalized.toString();
    }

    /**
     * Returns true for lowercased MySQL-like TIMESTAMP definitions that include
     * column attributes to preserve, while excluding plain TIMESTAMP precision
     * forms and WITH/WITHOUT TIME ZONE aliases that should keep normal handling.
     */
    private boolean isNativeMySqlTimestampDefinitionWithColumnAttributes(String lowerDefinition) {
        if (!lowerDefinition.matches("^timestamp(\\s|\\(|$).*")
                || lowerDefinition.matches("^timestamp\\s*(\\([^)]*\\))?\\s*$")) {
            return false;
        }

        return !lowerDefinition.matches("^timestamp\\s*(\\([^)]*\\))?\\s+(with|without)\\s+time\\s*zone$");
    }

    @Override
    public LoadDataChange.LOAD_DATA_TYPE getLoadTypeName() {
        return LoadDataChange.LOAD_DATA_TYPE.DATE;
    }


}
