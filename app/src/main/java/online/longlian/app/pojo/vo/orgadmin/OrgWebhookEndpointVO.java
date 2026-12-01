package online.longlian.app.pojo.vo.orgadmin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.WebhookEndpointStatus;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgWebhookEndpointVO {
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
