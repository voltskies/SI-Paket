package exception;

public class InternalException extends ApiException {
    public InternalException(String message) {
        super(message, 500);
    }

    public InternalException(String message, Throwable cause) {
        super(message, 500, cause);
    }
}
