package online.longlian.app.pojo.vo.open;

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
@Schema(description = "开放接口企划默认流程与固定分工配置")
public class OpenProjectWorkflowPresetVO {

    @JsonLongIdString
    @Schema(type = "string", description = "默认流程模板ID（仅当模板启用且对当前密钥用户可用时返回）")
    private Long defaultTaskTemplateId;

    @Schema(description = "默认流程模板名称（仅当模板启用且对当前密钥用户可用时返回）")
    private String defaultTaskTemplateName;

    @Schema(description = "当前启用有效的固定组员分工列表")
    private List<OpenProjectTaskAssigneeVO> assignees;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "开放接口企划固定组员分工项")
    public static class OpenProjectTaskAssigneeVO {

        @JsonLongIdString
        @Schema(type = "string", description = "原子任务ID")
        private Long baseTaskId;

        @Schema(description = "原子任务名称")
        private String baseTaskName;

        @JsonLongIdString
        @Schema(type = "string", description = "默认执行人用户ID")
        private Long userId;

        @Schema(description = "默认执行人昵称")
        private String nickname;
    }
}
