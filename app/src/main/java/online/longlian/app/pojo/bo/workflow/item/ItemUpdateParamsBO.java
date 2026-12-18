package online.longlian.app.pojo.bo.workflow.item;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ItemUpdateParamsBO {
    private Long projectId;
    private Long itemId;
    private Long orgId;
    private Long userId;
    private String title;
    @Builder.Default
    private boolean allowAdminOverride = true;
}
