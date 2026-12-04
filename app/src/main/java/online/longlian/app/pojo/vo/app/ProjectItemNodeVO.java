package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.ItemNodeState;
import online.longlian.common.enumeration.TaskInstanceStatus;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "项目流程节点")
public class ProjectItemNodeVO {

    @Schema(description = "节点名称")
    private String name;

    @Schema(description = "原子任务图标名称")
    private String baseTaskIcon;

    @Schema(description = "原子任务主题色，空为默认无色")
    private String baseTaskColor;

    @Schema(description = "节点顺序（相同值表示并行组）")
    private Integer sort;

    @Schema(description = "并行组内排序")
    private Integer parallelSort;

    @Schema(description = "节点状态")
    private ItemNodeState state;

    @Schema(description = "任务实例状态（PENDING 待接取、CLAIMED 已接取、COMPLETED 已完成）")
    private TaskInstanceStatus taskStatus;

    @Schema(description = "并行子任务数量")
    private Integer parallelCount;
}
