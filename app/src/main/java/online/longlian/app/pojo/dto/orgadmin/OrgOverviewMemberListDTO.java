package online.longlian.app.pojo.dto.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import online.longlian.app.common.enumeration.OrgOverviewMemberLoadState;
import online.longlian.app.common.enumeration.OrgOverviewMemberSortBy;
import online.longlian.app.pojo.dto.common.PageRequestDTO;

import java.time.LocalDate;

@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "组织协作概况成员在手情况查询参数")
public class OrgOverviewMemberListDTO extends PageRequestDTO {

    @Schema(description = "开始日期（yyyy-MM-dd），默认当年 1 月 1 日")
    private LocalDate startDate;

    @Schema(description = "结束日期（yyyy-MM-dd），默认今天")
    private LocalDate endDate;

    @Schema(description = "企划类型ID，不传表示全部类型")
    private Long typeId;

    @Schema(description = "任务定义ID，不传表示全部任务")
    private Long baseTaskId;

    @Schema(description = "成员在手状态筛选，默认 ALL")
    private OrgOverviewMemberLoadState loadState = OrgOverviewMemberLoadState.ALL;

    @Size(max = 50, message = "搜索关键词长度不能超过 50 个字符")
    @Schema(description = "昵称或用户名搜索关键词")
    private String keyword;

    @Schema(description = "排序方式，默认按可提交数从多到少")
    private OrgOverviewMemberSortBy sortBy = OrgOverviewMemberSortBy.SUBMITTABLE_DESC;
}
