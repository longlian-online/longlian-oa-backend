package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "阻塞项目摘要")
public class WorkshopBlockerItemVO {

    @JsonLongIdString
    @Schema(description = "项目ID")
    private Long itemId;

    @Schema(description = "项目名称")
    private String itemTitle;

    @Schema(description = "当前阶段序号（从 1 开始）")
    private int stageIndex;

    @Schema(description = "项目总阶段数")
    private int stageTotal;

    @Schema(description = "当前阶段已完成槽位数")
    private int stageCompletedCount;

    @Schema(description = "当前阶段总槽位数")
    private int stageNodeCount;

    @Schema(description = "是否全部任务已完成（待标记完成）")
    private boolean allCompleted;

    @Schema(description = "命中阻塞槽位中的最长停留小时数")
    private long maxStaleHours;

    @Schema(description = "命中阻塞槽位中的最长停留天数")
    private int maxStaleDays;

    @Schema(description = "命中的阻塞槽位列表")
    private List<WorkshopBlockerSlotVO> slots;
}
