package liquibase.exception;

/**
 * A snapshot file names an object type that is not a Liquibase database object type, or one that
 * is not on the classpath.
 */
public class UnsupportedSnapshotObjectTypeException extends UnexpectedLiquibaseException {

    private static final long serialVersionUID = 1L;

    public UnsupportedSnapshotObjectTypeException(String message) {
        super(message);
    }

    public UnsupportedSnapshotObjectTypeException(String message, Throwable cause) {
        super(message, cause);
    }
}
