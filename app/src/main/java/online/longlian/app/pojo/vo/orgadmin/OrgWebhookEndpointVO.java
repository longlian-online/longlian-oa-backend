package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.common.enumeration.WebhookEndpointStatus;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgWebhookEndpointVO {
    @JsonLongIdString
    @Schema(type = "string", description = "Webhook 端点ID")
    private Long id;
    private String name;
    private String url;
    private Boolean allowHttp;
    private List<String> events;
    private WebhookEndpointStatus status;
    private Integer consecutiveFailures;
    private LocalDateTime firstFailureAt;
    private LocalDateTime lastDeliveredAt;
    private Integer lastStatusCode;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
