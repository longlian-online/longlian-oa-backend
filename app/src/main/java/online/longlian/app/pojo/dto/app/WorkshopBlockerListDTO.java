package online.longlian.app.pojo.dto.app;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import online.longlian.app.common.enumeration.WorkshopBlockerScope;
import online.longlian.app.common.enumeration.WorkshopBlockerSortBy;
import online.longlian.app.common.enumeration.WorkshopBlockerType;
import online.longlian.app.pojo.dto.common.PageRequestDTO;

@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "工坊阻塞追踪分页查询参数")
public class WorkshopBlockerListDTO extends PageRequestDTO {

    @NotNull
    @Schema(description = "查询范围：MINE-我负责的企划，ORG-全组织（仅组织所有者或管理员可用）")
    private WorkshopBlockerScope scope = WorkshopBlockerScope.MINE;

    @NotNull
    @Schema(description = "阻塞类型：ALL-全部，UNCLAIMED-无人接取，CLAIMED_STALE-已接取未提交，READY_TO_COMPLETE-待标记完成")
    private WorkshopBlockerType blockerType = WorkshopBlockerType.ALL;

    @Min(value = 0, message = "最小停留天数不能为负数")
    @Schema(description = "最小停留天数筛选，0 或空表示不限")
    private Integer minStaleDays = 0;

    @Schema(description = "是否仅看曾被打回的阻塞槽位")
    private Boolean onlyRejected = Boolean.FALSE;

    @Size(max = 20, message = "企划类型名称长度不能超过20")
    @Schema(description = "企划类型名称，为空表示全部类型")
    private String projectType;

    @Positive(message = "组员ID必须为正整数")
    @Schema(type = "string", description = "接取组员用户ID，为空表示全部组员；仅筛选已接取未提交槽位的接取者，不筛选企划负责人")
    private Long assigneeId;

    @Size(max = 50, message = "搜索关键词长度不能超过50")
    @Schema(description = "关键词（企划名、项目名、槽位名、接取人或负责人昵称）")
    private String keyword;

    @NotNull
    @Schema(description = "排序：STALE_DESC-停留最久优先，STALE_ASC-停留最近优先")
    private WorkshopBlockerSortBy sortBy = WorkshopBlockerSortBy.STALE_DESC;
}
