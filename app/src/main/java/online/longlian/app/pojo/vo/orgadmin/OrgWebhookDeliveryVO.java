package online.longlian.app.pojo.vo.orgadmin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.WebhookDeliveryStatus;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgWebhookDeliveryVO {
    private Long id;
    private Long endpointId;
    private String eventId;
    private String eventType;
    private WebhookDeliveryStatus status;
    private Integer attemptCount;
    private Integer httpStatus;
    private Integer durationMs;
    private String responseSnippet;
    private String lastError;
    private LocalDateTime nextRetryAt;
    private LocalDateTime deliveredAt;
    private LocalDateTime createdAt;
    private String payload;
}
