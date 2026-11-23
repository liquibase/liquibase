package liquibase.exception;

/**
 * A changelog or snapshot value uses the {@code value!{type}} notation with a type Liquibase does
 * not accept, with a value that cannot be read as that type, or with a class that is not on the classpath.
 */
public class TypedValueNotationException extends UnexpectedLiquibaseException {

    private static final long serialVersionUID = 1L;

    public TypedValueNotationException(String message) {
        super(message);
    }

    public TypedValueNotationException(String message, Throwable cause) {
        super(message, cause);
    }
}
