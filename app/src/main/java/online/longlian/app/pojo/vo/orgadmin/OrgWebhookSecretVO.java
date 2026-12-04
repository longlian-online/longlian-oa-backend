package online.longlian.app.pojo.vo.orgadmin;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrgWebhookSecretVO {
    private Long id;
    private String secret;
}
