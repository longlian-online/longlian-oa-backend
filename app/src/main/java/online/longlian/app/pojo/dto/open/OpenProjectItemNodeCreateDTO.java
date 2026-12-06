package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "开放接口创建项目时的流程节点")
public class OpenProjectItemNodeCreateDTO {

    @NotNull(message = "原子任务不能为空")
    @Schema(type = "string", description = "原子任务ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long baseTaskId;

    @NotNull(message = "流程位置无效")
    @Min(value = 1, message = "流程位置无效")
    @Schema(description = "阶段序号，从 1 开始", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer sort;

    @NotNull(message = "流程位置无效")
    @Min(value = 1, message = "流程位置无效")
    @Schema(description = "阶段内并行序号，从 1 开始", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer parallelSort;

    @Size(max = 100, message = "节点名称不能超过 100 个字符")
    @Schema(description = "节点名称，空则使用原子任务名称")
    private String name;

    @Schema(type = "string", description = "执行人用户ID，空表示待接取")
    private Long assigneeId;
}
