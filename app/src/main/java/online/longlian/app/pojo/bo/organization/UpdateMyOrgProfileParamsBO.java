package online.longlian.app.pojo.bo.organization;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateMyOrgProfileParamsBO {
    private Long userId;
    private Long orgId;
    private String staffName;
}
