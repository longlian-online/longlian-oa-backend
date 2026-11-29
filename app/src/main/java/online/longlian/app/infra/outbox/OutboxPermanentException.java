package online.longlian.app.infra.outbox;

public class OutboxPermanentException extends RuntimeException {
    public OutboxPermanentException(String message) {
        super(message);
    }
}
