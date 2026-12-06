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
public class ProjectWorkflowPresetResultBO {

    private Long defaultTaskTemplateId;
    private String defaultTaskTemplateName;
    private boolean templateUsable;
    private List<TaskAssigneeResultBO> assignees;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TaskAssigneeResultBO {
        private Long baseTaskId;
        private String baseTaskName;
        private String baseTaskIcon;
        private Long userId;
        private String nickname;
        private String avatarUrl;
    }
}
