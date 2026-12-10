package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "成员在手状态客观分桶计数")
public class OrgOverviewMemberLoadCountsVO {

    @Schema(description = "启用成员总数")
    private int allCount;

    @Schema(description = "当前有可提交任务的成员数")
    private int submittableCount;

    @Schema(description = "当前仅有等前置任务的成员数")
    private int waitingOnlyCount;

    @Schema(description = "当前无在手任务的成员数")
    private int idleCount;
}
