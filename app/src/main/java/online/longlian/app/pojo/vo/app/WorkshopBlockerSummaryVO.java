package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "阻塞分类汇总计数（忽略阻塞类型筛选，按项目数计）")
public class WorkshopBlockerSummaryVO {

    @Schema(description = "全部阻塞项目数")
    private int allItemCount;

    @Schema(description = "包含无人接取槽位的项目数")
    private int unclaimedItemCount;

    @Schema(description = "包含已接取未提交槽位的项目数")
    private int claimedStaleItemCount;

    @Schema(description = "待标记完成的项目数")
    private int readyToCompleteItemCount;
}
