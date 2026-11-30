package online.longlian.app.pojo.vo.orgadmin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgWebhookTestResultVO {
    private boolean success;
    private Integer httpStatus;
    private Integer durationMs;
    private String responseSnippet;
    private String errorMessage;
}
