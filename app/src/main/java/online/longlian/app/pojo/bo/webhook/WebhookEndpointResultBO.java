package online.longlian.app.pojo.bo.webhook;

import lombok.Builder;
import online.longlian.common.enumeration.WebhookEndpointStatus;

import java.time.LocalDateTime;
import java.util.List;

@Builder
public record WebhookEndpointResultBO(
        Long id,
        String name,
        String url,
        Boolean allowHttp,
        List<String> events,
        WebhookEndpointStatus status,
        Integer consecutiveFailures,
        LocalDateTime firstFailureAt,
        LocalDateTime lastDeliveredAt,
        Integer lastStatusCode,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
