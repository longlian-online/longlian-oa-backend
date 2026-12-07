package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "开放接口更新企划默认流程与固定分工请求")
public class OpenProjectWorkflowPresetUpdateDTO {

    @Schema(type = "string", description = "默认流程模板ID，空表示不指定")
    private Long defaultTaskTemplateId;

    @NotNull(message = "固定分工列表不能为空")
    @Valid
    @Size(max = 100, message = "固定分工最多配置 100 项")
    @Schema(description = "原子任务固定组员列表，空数组表示清空全部固定分工", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<OpenProjectTaskAssigneeDTO> assignees;

    @Data
    @Schema(description = "开放接口企划原子任务固定分工项")
    public static class OpenProjectTaskAssigneeDTO {

        @NotNull(message = "原子任务不能为空")
        @Schema(type = "string", description = "原子任务ID", requiredMode = Schema.RequiredMode.REQUIRED)
        private Long baseTaskId;

        @NotNull(message = "组员不能为空")
        @Schema(type = "string", description = "默认执行人用户ID", requiredMode = Schema.RequiredMode.REQUIRED)
        private Long userId;
    }
}
