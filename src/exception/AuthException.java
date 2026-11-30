package exception;

public class AuthException extends ApiException {
    public AuthException(String message) {
        super(message, 401);
    }
}
