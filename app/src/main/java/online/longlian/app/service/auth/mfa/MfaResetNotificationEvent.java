package online.longlian.app.service.auth.mfa;

/**
 * 系统管理员重置用户 2FA 后发布的领域事件，用于事务提交后异步发送安全通知邮件。
 */
public record MfaResetNotificationEvent(String email, String username, String reason) {
}
