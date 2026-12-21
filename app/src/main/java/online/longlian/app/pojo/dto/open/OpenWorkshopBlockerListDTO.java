package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import online.longlian.app.common.enumeration.WorkshopBlockerScope;
import online.longlian.app.common.enumeration.WorkshopBlockerSortBy;
import online.longlian.app.common.enumeration.WorkshopBlockerType;

@Data
@Schema(description = "开放接口工坊阻塞追踪查询请求（默认 MINE 查询本人负责企划，具备企划代管权限可传 ORG 查询全组织）")
public class OpenWorkshopBlockerListDTO {

    @Schema(description = "查询范围：MINE-我负责的企划，ORG-全组织（需具备企划代管权限）", defaultValue = "MINE")
    private WorkshopBlockerScope scope = WorkshopBlockerScope.MINE;

    @Schema(description = "阻塞类型：ALL-全部（默认），UNCLAIMED-无人接取，CLAIMED_STALE-已接取未提交，READY_TO_COMPLETE-待标记完成")
    private WorkshopBlockerType blockerType = WorkshopBlockerType.ALL;

    @Min(value = 0, message = "最小停留天数不能为负数")
    @Schema(description = "最小停留天数筛选，0 或空表示不限")
    private Integer minStaleDays = 0;

    @Schema(description = "是否仅看曾被打回的阻塞槽位，默认 false")
    private Boolean onlyRejected = Boolean.FALSE;

    @Positive(message = "企划类型ID必须为正整数")
    @Schema(type = "string", description = "企划类型ID筛选")
    private Long typeId;

    @Positive(message = "组员ID必须为正整数")
    @Schema(type = "string", description = "接取组员用户ID筛选（仅筛选已接取未提交槽位的接取者）")
    private Long assigneeId;

    @Size(max = 50, message = "搜索关键词长度不能超过50")
    @Schema(description = "关键词（匹配企划名、项目名、槽位名、接取人或负责人昵称）")
    private String keyword;

    @Schema(description = "排序：STALE_DESC-停留最久优先（默认），STALE_ASC-停留最近优先")
    private WorkshopBlockerSortBy sortBy = WorkshopBlockerSortBy.STALE_DESC;

    @Min(value = 1, message = "页码最小为 1")
    @Schema(description = "页码，从 1 开始，默认 1")
    private Integer pageNum = 1;

    @Min(value = 1, message = "每页条数最小为 1")
    @Max(value = 100, message = "每页条数最大为 100")
    @Schema(description = "每页企划数，默认 20，上限 100")
    private Integer pageSize = 20;
}
