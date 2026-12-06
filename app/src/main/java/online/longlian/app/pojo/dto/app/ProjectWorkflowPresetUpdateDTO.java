package online.longlian.app.pojo.dto.app;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "更新企划默认流程与固定分工请求")
public class ProjectWorkflowPresetUpdateDTO {

    @Schema(type = "string", description = "默认流程模板ID，空表示不指定")
    private Long defaultTaskTemplateId;

    @NotNull(message = "固定分工列表不能为空")
    @Valid
    @Size(max = 100, message = "固定分工最多配置 100 项")
    @Schema(description = "原子任务固定组员列表，空数组表示清空全部固定分工", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<TaskAssigneeItemDTO> assignees;

    @Data
    @Schema(description = "企划原子任务固定分工项")
    public static class TaskAssigneeItemDTO {

        @NotNull(message = "请选择原子任务")
        @Schema(type = "string", description = "原子任务ID", requiredMode = Schema.RequiredMode.REQUIRED)
        private Long baseTaskId;

        @NotNull(message = "请选择组员")
        @Schema(type = "string", description = "组员用户ID", requiredMode = Schema.RequiredMode.REQUIRED)
        private Long userId;
    }
}
