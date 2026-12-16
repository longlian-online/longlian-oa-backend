package online.longlian.app.pojo.bo.workflow.task;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskInstanceRejectParamsBO {
    private Long instanceId;
    private Long userId;
    private Long orgId;
    private String expectedRevision;
    private String reviewComment;
    @Builder.Default
    private boolean allowAdminOverride = true;
}
