package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "组织协作概况整体摘要")
public class OrgOverviewSummaryVO {

    @Schema(description = "实际生效开始日期（yyyy-MM-dd）")
    private String startDate;

    @Schema(description = "实际生效结束日期（yyyy-MM-dd）")
    private String endDate;

    @Schema(description = "时间范围天数（含起止日）")
    private int days;

    @Schema(description = "本期标记完成的项目数")
    private int completedItemCount;

    @Schema(description = "本期新开的项目数")
    private int createdItemCount;

    @Schema(description = "本期标记完成项目的平均用时（天），无完成项目时为空")
    private Double avgItemCompletionDays;

    @Schema(description = "本期完成的任务实例数")
    private int completedTaskCount;

    @Schema(description = "本期完成任务涉及的去重企划数")
    private int touchedProjectCount;

    @Schema(description = "本期完成任务中未被退回过的一次完成比例（0-100），无完成任务时为空")
    private Integer firstPassRate;

    @Schema(description = "当前阶段待接取空位数（此刻快照）")
    private int unclaimedSlotCount;

    @Schema(description = "当前阶段已接取且超过 7 天未提交的任务数（此刻快照）")
    private int staleOver7DaysCount;

    @Schema(description = "本期有完成任务的启用成员数")
    private int activeMemberCount;

    @Schema(description = "组织当前启用成员总数")
    private int enabledMemberCount;

    @Schema(description = "按区间跨度自适应分桶的走势序列")
    private List<OrgOverviewTrendPointVO> trend;

    @Schema(description = "当前组织企划类型筛选项")
    private List<OrgOverviewOptionVO> projectTypes;
}
