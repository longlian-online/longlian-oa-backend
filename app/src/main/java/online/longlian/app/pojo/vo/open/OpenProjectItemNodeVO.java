package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.common.enumeration.TaskInstanceStatus;

/**
 * 开放面企划下项目条目的任务流节点摘要。字段冻结：只增不删；不含提交表单快照（走任务流接口）。
 */
@Data
@Schema(description = "开放接口项目节点摘要")
public class OpenProjectItemNodeVO {

    @JsonLongIdString
    @Schema(type = "string", description = "任务实例ID")
    private Long taskInstanceId;

    @JsonLongIdString
    @Schema(type = "string", description = "原子任务ID")
    private Long baseTaskId;

    @Schema(description = "节点名称")
    private String name;

    @Schema(description = "阶段顺序")
    private Integer sort;

    @Schema(description = "并行组内顺序")
    private Integer parallelSort;

    @Schema(description = "任务状态：PENDING-待接取，CLAIMED-待提交，COMPLETED-已完成")
    private TaskInstanceStatus taskStatus;

    @Schema(description = "任务修订号，接取/放弃操作的乐观锁")
    private Long revision;
}
