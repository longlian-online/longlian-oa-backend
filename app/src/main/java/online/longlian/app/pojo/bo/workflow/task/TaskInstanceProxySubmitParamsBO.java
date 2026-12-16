package online.longlian.app.pojo.bo.workflow.task;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskInstanceProxySubmitParamsBO {
    private Long instanceId;
    private Long userId;
    private Long orgId;
    private Long assigneeId;
    private LocalDateTime submittedAt;
    private String expectedRevision;
    private Map<String, Object> values;
    private String handoverNote;
    @Builder.Default
    private boolean allowAdminOverride = true;
}
