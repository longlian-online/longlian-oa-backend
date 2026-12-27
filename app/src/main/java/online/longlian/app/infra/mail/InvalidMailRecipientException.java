package online.longlian.app.infra.mail;

/**
 * 邮件收件人地址全部无效（本地语法校验未通过或全部被 SMTP 永久拒绝）时抛出的异常。
 * <p>
 * 异常消息经过脱敏处理，仅包含统计信息，不包含任何收件人邮箱明文。
 */
public class InvalidMailRecipientException extends RuntimeException {

    public InvalidMailRecipientException(String message) {
        super(message);
    }

    public InvalidMailRecipientException(String message, Throwable cause) {
        super(message, cause);
    }
}
