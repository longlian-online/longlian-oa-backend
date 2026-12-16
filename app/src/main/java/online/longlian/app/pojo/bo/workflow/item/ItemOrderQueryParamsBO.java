package online.longlian.app.pojo.bo.workflow.item;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ItemOrderQueryParamsBO {
    private Long projectId;
    private Long orgId;
    private Long operatorId;
    @Builder.Default
    private boolean allowAdminOverride = true;
}
