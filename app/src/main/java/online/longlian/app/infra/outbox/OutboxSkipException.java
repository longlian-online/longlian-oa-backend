package online.longlian.app.infra.outbox;

public class OutboxSkipException extends RuntimeException {
    public OutboxSkipException(String message) {
        super(message);
    }
}
