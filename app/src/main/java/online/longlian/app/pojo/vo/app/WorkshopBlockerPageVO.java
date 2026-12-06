package online.longlian.app.pojo.vo.app;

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
@Schema(description = "工坊阻塞追踪分页响应")
public class WorkshopBlockerPageVO {

    @Schema(description = "当前用户是否允许切换至全组织视角")
    private boolean canViewOrg;

    @Schema(description = "当前范围与条件下的阻塞分类汇总")
    private WorkshopBlockerSummaryVO summary;

    @Schema(description = "命中筛选条件的企划总数")
    private long total;

    @Schema(description = "当前页按企划分组的阻塞项目")
    private List<WorkshopBlockerProjectVO> list;
}
