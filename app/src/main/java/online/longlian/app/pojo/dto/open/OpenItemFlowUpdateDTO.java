package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "开放接口编辑项目工作流请求")
public class OpenItemFlowUpdateDTO {

    @Valid
    @NotEmpty(message = "请至少保留一个任务节点")
    @Schema(description = "保存后的全部任务流节点；已有节点须携带 nodeId 与 revision，新节点不传 nodeId",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private List<OpenItemFlowNodeUpdateDTO> nodes;

    @Valid
    @Schema(description = "从当前任务流移除的未接取且无提交历史节点列表，须携带 nodeId 与 revision")
    private List<OpenItemFlowRemovedNodeDTO> removed;

    @Data
    @Schema(description = "任务流节点编辑项")
    public static class OpenItemFlowNodeUpdateDTO {

        @Positive(message = "节点ID必须为正整数")
        @Schema(type = "string", description = "已有项目任务节点ID（来自 GET /open/v1/items/{itemId}/flow 的 nodeId），新节点不传")
        private Long nodeId;

        @PositiveOrZero(message = "任务修订号不能为负数")
        @Schema(description = "已有节点的当前任务 revision，新节点不传")
        private Long revision;

        @NotNull(message = "原子任务不能为空")
        @Positive(message = "原子任务ID必须为正整数")
        @Schema(type = "string", description = "原子任务ID", requiredMode = Schema.RequiredMode.REQUIRED)
        private Long baseTaskId;

        @NotNull(message = "步骤顺序不能为空")
        @Min(value = 1, message = "步骤顺序不能小于 1")
        @Schema(description = "阶段顺序（从 1 开始，相同值表示同阶段并行）", requiredMode = Schema.RequiredMode.REQUIRED)
        private Integer sort;

        @NotNull(message = "并行顺序不能为空")
        @Min(value = 1, message = "并行顺序不能小于 1")
        @Schema(description = "同阶段并行组内顺序（从 1 开始）", requiredMode = Schema.RequiredMode.REQUIRED)
        private Integer parallelSort;

        @Size(max = 100, message = "节点名称不能超过 100 个字符")
        @Schema(description = "自定义节点名；留空时已有节点保持原名，新节点默认使用原子任务名称")
        private String name;
    }

    @Data
    @Schema(description = "移除的任务流节点项")
    public static class OpenItemFlowRemovedNodeDTO {

        @NotNull(message = "节点ID不能为空")
        @Positive(message = "节点ID必须为正整数")
        @Schema(type = "string", description = "要移除的已有节点ID", requiredMode = Schema.RequiredMode.REQUIRED)
        private Long nodeId;

        @NotNull(message = "任务修订号不能为空")
        @PositiveOrZero(message = "任务修订号不能为负数")
        @Schema(description = "该节点的当前任务 revision", requiredMode = Schema.RequiredMode.REQUIRED)
        private Long revision;
    }
}
