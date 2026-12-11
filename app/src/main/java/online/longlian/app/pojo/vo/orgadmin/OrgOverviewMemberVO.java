package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "组织协作概况成员在手与本期完成记录")
public class OrgOverviewMemberVO {

    @JsonLongIdString
    @Schema(type = "string", description = "组织成员ID")
    private Long memberId;

    @JsonLongIdString
    @Schema(type = "string", description = "用户ID")
    private Long userId;

    @Schema(description = "展示昵称")
    private String nickname;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "头像读取链接（64x64 缩放规格）")
    private String avatarUrl;

    @Schema(description = "当前可直接提交的任务数（此刻快照）")
    private int submittableCount;

    @Schema(description = "当前等待前置阶段完成的任务数（此刻快照）")
    private int waitingCount;

    @Schema(description = "当前在手任务总数（可提交 + 等前置）")
    private int totalClaimedCount;

    @Schema(description = "当前可提交任务中最久未交天数，无可提交任务时为空")
    private Integer maxStaleDays;

    @Schema(description = "当前启用企划下的固定分工数（此刻快照）")
    private int fixedAssignmentCount;

    @Schema(description = "本期完成任务总数")
    private int periodCompletedCount;

    @Schema(description = "本期完成的主要任务拆分（最多 3 项）")
    private List<OrgOverviewMemberTaskCountVO> taskBreakdown;

    @Schema(description = "最近一次任务提交时间")
    private LocalDateTime lastSubmittedAt;
}
