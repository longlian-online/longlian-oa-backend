package online.longlian.app.infra.mail;

/**
 * SMTP 邮件传输或网络异常（脱敏后可安全写入 {@code outbox_message.last_error}，不含收件人邮箱与正文）。
 */
public class MailDeliveryException extends RuntimeException {

    public MailDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
