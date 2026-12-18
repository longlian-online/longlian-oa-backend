package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.common.enumeration.TaskInstanceStatus;

import java.util.List;

/**
 * 开放面新建项目返回的任务流节点信息。字段冻结：只增不删。
 */
@Data
@Schema(description = "开放接口项目节点信息")
public class OpenProjectItemNodeVO {

    @JsonLongIdString
    @Schema(type = "string", description = "项目任务节点ID")
    private Long nodeId;

    @JsonLongIdString
    @Schema(type = "string", description = "任务实例ID")
    private Long taskInstanceId;

    @JsonLongIdString
    @Schema(type = "string", description = "原子任务ID")
    private Long baseTaskId;

    @Schema(description = "节点名称")
    private String name;

    @Schema(description = "提交字段快照，自动化按此组装提交 values")
    private List<OpenSubmitFieldVO> submitFields;

    @Schema(description = "阶段顺序")
    private Integer sort;

    @Schema(description = "并行组内顺序")
    private Integer parallelSort;

    @Schema(description = "任务状态：PENDING-待接取，CLAIMED-待提交，COMPLETED-已完成")
    private TaskInstanceStatus taskStatus;

    @Schema(description = "任务修订号，接取/放弃操作的乐观锁")
    private Long revision;

    @Schema(description = "预分配的接取人，未指定为空")
    private OpenUserRefVO assignee;
}
