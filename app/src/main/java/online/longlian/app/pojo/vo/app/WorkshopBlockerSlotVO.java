package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.app.common.enumeration.WorkshopBlockerType;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "阻塞槽位明细")
public class WorkshopBlockerSlotVO {

    @JsonLongIdString
    @Schema(description = "任务实例ID（待标记完成时为空）")
    private Long instanceId;

    @Schema(description = "阻塞类型")
    private WorkshopBlockerType kind;

    @Schema(description = "节点名称（待标记完成时为空）")
    private String nodeName;

    @Schema(description = "同阶段并行槽位序号（从 1 开始）")
    private Integer slotIndex;

    @Schema(description = "同阶段并行槽位总数")
    private Integer slotTotal;

    @Schema(description = "同名节点跨阶段步次（仅跨阶段重名时有值）")
    private Integer serialStep;

    @JsonLongIdString
    @Schema(description = "接取人ID（仅已接取未提交时有值）")
    private Long assigneeId;

    @Schema(description = "接取人昵称")
    private String assigneeNickname;

    @Schema(description = "接取人头像（64x64）")
    private String assigneeAvatarUrl;

    @Schema(description = "本次阻塞起算时间")
    private LocalDateTime blockedSince;

    @Schema(description = "停留小时数（向下取整）")
    private long staleHours;

    @Schema(description = "停留天数（按 24 小时向下取整）")
    private int staleDays;

    @Schema(description = "该任务是否曾被打回")
    private boolean wasRejected;

    @Schema(description = "接取人最近保存草稿时间（仅展示提示，不改变停留时长）")
    private LocalDateTime draftUpdatedAt;
}
