package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "企划默认流程与固定分工配置")
public class ProjectWorkflowPresetVO {

    @JsonLongIdString
    @Schema(type = "string", description = "默认流程模板ID（已禁用或未设置时为空）")
    private Long defaultTaskTemplateId;

    @Schema(description = "默认流程模板名称（已禁用或未设置时为空）")
    private String defaultTaskTemplateName;

    @Schema(description = "当前操作者是否可直接选用该默认模板创建项目")
    private Boolean templateUsable;

    @Schema(description = "当前启用有效的固定组员分工列表")
    private List<ProjectTaskAssigneeVO> assignees;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "企划固定组员分工项")
    public static class ProjectTaskAssigneeVO {

        @JsonLongIdString
        @Schema(type = "string", description = "原子任务ID")
        private Long baseTaskId;

        @Schema(description = "原子任务名称")
        private String baseTaskName;

        @Schema(description = "原子任务图标")
        private String baseTaskIcon;

        @JsonLongIdString
        @Schema(type = "string", description = "默认执行人用户ID")
        private Long userId;

        @Schema(description = "默认执行人昵称")
        private String nickname;

        @Schema(description = "默认执行人头像读取链接（64x64）")
        private String avatarUrl;
    }
}
