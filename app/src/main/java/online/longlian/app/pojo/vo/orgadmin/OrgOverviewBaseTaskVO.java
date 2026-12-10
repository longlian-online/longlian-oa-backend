package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "组织协作概况各环节（任务定义）情况")
public class OrgOverviewBaseTaskVO {

    @JsonLongIdString
    @Schema(type = "string", description = "任务定义ID")
    private Long baseTaskId;

    @Schema(description = "任务定义名称")
    private String name;

    @Schema(description = "Lucide 图标名称")
    private String icon;

    @Schema(description = "当前阶段待接取空位数（此刻快照）")
    private int unclaimedCount;

    @Schema(description = "当前已接取未提交数（此刻快照）")
    private int inProgressCount;

    @Schema(description = "本期完成过该任务的去重人数")
    private int activeMemberCount;

    @Schema(description = "当前手头接取了该任务的去重人数（此刻快照）")
    private int holdingMemberCount;

    @Schema(description = "本期完成数")
    private int completedCount;

    @Schema(description = "本期常见用时（中位数，天，已扣除等待前置阶段时间），无完成时为空")
    private Double medianDurationDays;

    @Schema(description = "本期一次完成比例（0-100），无完成时为空")
    private Integer firstPassRate;

    @Schema(description = "本期是否仅 1 人参与（人手偏紧提示）")
    private boolean singleContributor;
}
