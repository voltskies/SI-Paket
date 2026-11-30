package exception;

public class DatabaseException extends ApiException {
    public DatabaseException(String message) {
        super(message, 500);
    }

    public DatabaseException(String message, Throwable cause) {
        super(message, 500, cause);
    }
}
