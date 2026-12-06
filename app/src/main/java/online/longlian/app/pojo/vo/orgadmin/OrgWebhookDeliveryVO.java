package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.common.enumeration.WebhookDeliveryStatus;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgWebhookDeliveryVO {
    @JsonLongIdString
    @Schema(type = "string", description = "投递记录ID")
    private Long id;
    @JsonLongIdString
    @Schema(type = "string", description = "Webhook 端点ID")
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
