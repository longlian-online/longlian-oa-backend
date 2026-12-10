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
@Schema(description = "组织协作概况走势分桶")
public class OrgOverviewTrendPointVO {

    @Schema(description = "横轴展示标签")
    private String label;

    @Schema(description = "分桶开始日期（yyyy-MM-dd）")
    private String startDate;

    @Schema(description = "分桶结束日期（yyyy-MM-dd）")
    private String endDate;

    @Schema(description = "分桶内完成任务数")
    private int completedTaskCount;

    @Schema(description = "分桶内新开项目数")
    private int createdItemCount;

    @Schema(description = "分桶内标记完成项目数")
    private int completedItemCount;
}
