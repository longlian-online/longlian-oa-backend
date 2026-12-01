package online.longlian.app.pojo.bo.webhook;

import lombok.Builder;
import online.longlian.common.enumeration.WebhookDeliveryStatus;

import java.time.LocalDateTime;

@Builder
public record WebhookDeliveryResultBO(
        Long id,
        Long endpointId,
        String eventId,
        String eventType,
        WebhookDeliveryStatus status,
        Integer attemptCount,
        Integer httpStatus,
        Integer durationMs,
        String responseSnippet,
        String lastError,
        LocalDateTime nextRetryAt,
        LocalDateTime deliveredAt,
        LocalDateTime createdAt,
        String payload
) {
}
