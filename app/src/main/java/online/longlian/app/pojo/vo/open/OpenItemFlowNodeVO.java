package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.common.enumeration.TaskInstanceStatus;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 开放面任务流节点。字段冻结：只增不删；不含图标。
 */
@Data
@Schema(description = "开放接口任务流节点")
public class OpenItemFlowNodeVO {

    @JsonLongIdString
    @Schema(type = "string", description = "项目任务节点ID（用于编辑任务流时匹配已有节点）")
    private Long nodeId;

    @JsonLongIdString
    @Schema(type = "string", description = "原子任务ID")
    private Long baseTaskId;

    @Schema(description = "节点名称")
    private String name;

    @Schema(description = "提交字段快照，自动化按此组装 values")
    private List<OpenSubmitFieldVO> submitFields;

    @Schema(description = "阶段顺序")
    private Integer sort;

    @Schema(description = "并行组内顺序")
    private Integer parallelSort;

    @Schema(description = "同阶段槽位序号，从 1 开始")
    private Integer slotIndex;

    @Schema(description = "同阶段槽位总数")
    private Integer slotTotal;

    @Schema(description = "同名任务跨阶段出现的位次，仅一个阶段时为空")
    private Integer serialStep;

    @JsonLongIdString
    @Schema(type = "string", description = "任务实例ID")
    private Long taskInstanceId;

    @Schema(description = "任务状态：PENDING-待接取，CLAIMED-待提交，COMPLETED-已完成")
    private TaskInstanceStatus taskStatus;

    @Schema(description = "任务修订号，接取/放弃/提交操作的乐观锁")
    private Long revision;

    @Schema(description = "该节点当前是否允许在编辑任务流时移除（未接取且无提交历史）")
    private Boolean removable;

    @Schema(description = "当前接取人，未接取为空")
    private OpenUserRefVO assignee;

    @Schema(description = "接取时间，未接取为空")
    private LocalDateTime claimedAt;

    @Schema(description = "完成时间，未完成为空")
    private LocalDateTime completedAt;
}
