package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.app.common.enumeration.MyTaskBucket;
import online.longlian.common.enumeration.TaskInstanceStatus;

import java.time.LocalDateTime;

/**
 * 开放面我的待办条目。字段冻结：只增不删。
 */
@Data
@Schema(description = "开放接口我的待办")
public class OpenMyTaskVO {

    @JsonLongIdString
    @Schema(type = "string", description = "任务实例ID")
    private Long taskInstanceId;

    @Schema(description = "任务节点名")
    private String nodeName;

    @JsonLongIdString
    @Schema(type = "string", description = "原子任务ID")
    private Long baseTaskId;

    @JsonLongIdString
    @Schema(type = "string", description = "所属项目ID")
    private Long itemId;

    @Schema(description = "所属项目标题")
    private String itemTitle;

    @JsonLongIdString
    @Schema(type = "string", description = "所属企划ID")
    private Long projectId;

    @Schema(description = "所属企划标题")
    private String projectName;

    @Schema(description = "任务状态，待办恒为 CLAIMED")
    private TaskInstanceStatus taskStatus;

    @Schema(description = "任务修订号，接取/放弃/提交操作的乐观锁")
    private Long revision;

    @Schema(description = "接取时间")
    private LocalDateTime claimedAt;

    @Schema(description = "分组：SUBMITTABLE-可提交，WAITING-等前置")
    private MyTaskBucket bucket;

    @Schema(description = "本次接取后是否曾被打回重做")
    private boolean rejected;

    @Schema(description = "阶段顺序")
    private Integer stageSort;

    @Schema(description = "同阶段槽位序号，从 1 开始")
    private Integer slotIndex;

    @Schema(description = "同阶段槽位总数")
    private Integer slotTotal;

    @Schema(description = "同名任务跨阶段出现的位次，仅一个阶段时为空")
    private Integer serialStep;

    @Schema(description = "阻塞当前任务的最近未完成前置节点名（SUBMITTABLE 时为空）")
    private String waitingStageName;

    @Schema(description = "阻塞前置节点的同阶段槽位序号")
    private Integer waitingSlotIndex;

    @Schema(description = "阻塞前置节点的同阶段槽位总数")
    private Integer waitingSlotTotal;

    @Schema(description = "阻塞前置节点跨阶段位次")
    private Integer waitingSerialStep;
}
