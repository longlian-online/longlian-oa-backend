package online.longlian.app.usecase.notification;

/**
 * 入组申请通过邮件的 Outbox 消息载荷。
 */
public record GroupApplicationApprovedPayload(
        Long applicationId,
        Long orgId,
        Long userId) {
}
