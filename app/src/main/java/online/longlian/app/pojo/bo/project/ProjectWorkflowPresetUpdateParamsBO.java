package online.longlian.app.pojo.bo.project;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectWorkflowPresetUpdateParamsBO {

    private Long projectId;
    private Long orgId;
    private Long operatorId;
    private boolean allowAdminOverride;
    @Builder.Default
    private boolean allowPersonalTemplate = true;
    private Long defaultTaskTemplateId;
    private List<TaskAssigneeParamsBO> assignees;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TaskAssigneeParamsBO {
        private Long baseTaskId;
        private Long userId;
    }
}
