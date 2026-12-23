package liquibase.serializer;

import liquibase.GlobalConfiguration;
import liquibase.Scope;
import liquibase.exception.TypedValueNotationException;
import liquibase.statement.DatabaseFunction;
import liquibase.util.ISODateFormat;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reads the {@code value!{type}} notation snapshot serializers write for typed values.
 * Accepted types: the JDK number and date types, {@code String}, {@code Boolean},
 * {@link DatabaseFunction} and its subclasses, enums in Liquibase's own packages (which include
 * extensions), and any enum, number and date types listed in
 * {@link GlobalConfiguration#TRUSTED_VALUE_CLASSES}. Classes on the classpath in those packages or
 * subclassing {@code DatabaseFunction} are Liquibase or installed extension code and are trusted
 * like any extension. A named class is not initialized until it has passed the check.
 */
public final class TypedValueNotation {

    /** Group 1 is the value, group 2 the type name. */
    public static final Pattern PATTERN = Pattern.compile("(.*)!\\{(.*)\\}");

    private static final Set<Class<?>> VALUE_TYPES = Set.of(
            Integer.class, Long.class, Short.class, Byte.class, Float.class, Double.class,
            BigInteger.class, BigDecimal.class,
            Date.class, java.sql.Date.class, java.sql.Time.class, java.sql.Timestamp.class,
            String.class, Boolean.class);

    private static final List<String> ENUM_PACKAGES = List.of("liquibase.", "org.liquibase.", "com.liquibase.", "com.datical.");

    private TypedValueNotation() {
    }

    /**
     * Returns the object {@code value} describes, or {@code value} itself when it does not use the notation.
     *
     * @throws TypedValueNotationException if the notation names a type Liquibase does not write,
     *                                     or the value cannot be read as that type
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Object read(String value) {
        Matcher matcher = PATTERN.matcher(value);
        if (!matcher.matches()) {
            return value;
        }
        String stringValue = matcher.group(1);
        String typeName = matcher.group(2);
        Class<?> type = loadAllowedType(typeName);
        try {
            if (Date.class.isAssignableFrom(type)) {
                Date date = new ISODateFormat().parse(stringValue);
                return type.getConstructor(long.class).newInstance(date.getTime());
            }
            if (type.isEnum()) {
                return Enum.valueOf((Class<? extends Enum>) type, stringValue);
            }
            return type.getConstructor(String.class).newInstance(stringValue);
        } catch (Exception | LinkageError e) {
            // The cause is not chained: its message usually repeats the value, which may hold an expanded changelog property.
            Scope.getCurrentScope().getLog(TypedValueNotation.class).fine("Cannot read a value as " + typeName + ": " + e.getClass().getName());
            throw new TypedValueNotationException("A value written with the '!{" + typeName + "}' notation cannot be read as " + typeName + ". "
                    + "Correct the value (dates use the ISO format, for example 2026-01-31T10:15:30), "
                    + "or remove the '!{" + typeName + "}' suffix to use the text as a plain value.");
        }
    }

    private static Class<?> loadAllowedType(String typeName) {
        Class<?> type;
        try {
            type = Class.forName(typeName, false, TypedValueNotation.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            // The cause is not chained, so the CLI reports this message and not the bare class name.
            Scope.getCurrentScope().getLog(TypedValueNotation.class).fine("Cannot load " + typeName, e);
            throw new TypedValueNotationException("The value notation '!{" + typeName + "}' names a class that is not on the classpath. "
                    + "If " + typeName + " comes from a Liquibase extension, install that extension and run the command again. "
                    + "Otherwise remove the '!{" + typeName + "}' suffix to use the text as a plain value.");
        }
        if (isBuiltIn(type)) {
            return type;
        }
        if (!trustedTypeNames().contains(type.getName())) {
            throw new TypedValueNotationException("The value notation '!{" + typeName + "}' names a type Liquibase does not read from changelogs or snapshots. "
                    + "If " + typeName + " is an enum, number or date type from an extension you trust, add it to the 'liquibase.trustedValueClasses' setting "
                    + "(--trusted-value-classes), written exactly as shown here (nested classes use '$', as in Outer$Inner), and run the command again. "
                    + "Otherwise remove the '!{" + typeName + "}' suffix to use the text as a plain value; the notation accepts JDK number, date, "
                    + "String and Boolean types, Liquibase database functions and Liquibase enums.");
        }
        if (!isTrustableKind(type)) {
            throw new TypedValueNotationException("The class " + typeName + " is listed in the 'liquibase.trustedValueClasses' setting, but only enum, number and date "
                    + "classes can be trusted there, so the value notation '!{" + typeName + "}' is still rejected. "
                    + "Remove " + typeName + " from 'liquibase.trustedValueClasses', and remove the '!{" + typeName + "}' suffix to use the text as a plain value.");
        }
        return type;
    }

    private static boolean isBuiltIn(Class<?> type) {
        if (VALUE_TYPES.contains(type) || DatabaseFunction.class.isAssignableFrom(type)) {
            return true;
        }
        return type.isEnum() && ENUM_PACKAGES.stream().anyMatch(type.getName()::startsWith);
    }

    private static boolean isTrustableKind(Class<?> type) {
        return type.isEnum() || Number.class.isAssignableFrom(type) || Date.class.isAssignableFrom(type);
    }

    private static Set<String> trustedTypeNames() {
        String configured = GlobalConfiguration.TRUSTED_VALUE_CLASSES.getCurrentValue();
        if (configured == null || configured.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(configured.split(","))
                .map(String::trim)
                .filter(name -> !name.isEmpty())
                .collect(Collectors.toSet());
    }
}
