package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrgWebhookSecretVO {
    @JsonLongIdString
    @Schema(type = "string", description = "Webhook 端点ID")
    private Long id;
    private String secret;
}
