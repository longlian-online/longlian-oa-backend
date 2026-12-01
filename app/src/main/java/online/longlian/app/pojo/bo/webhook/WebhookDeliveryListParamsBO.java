package online.longlian.app.pojo.bo.webhook;

import lombok.Builder;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.common.enumeration.WebhookDeliveryStatus;

@Builder
public record WebhookDeliveryListParamsBO(
        Long orgId,
        Long endpointId,
        WebhookDeliveryStatus status,
        String eventType,
        PageParamsBO page
) {
}
