package online.longlian.app.usecase.webhook;

/**
 * Outbox 消息中携带的组织 Webhook 投递引用。
 */
public record OrgWebhookOutboxPayload(Long deliveryId, Long orgId) {
}
