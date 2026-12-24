package online.longlian.app.pojo.dto.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import online.longlian.app.common.enumeration.ProjectLookupSort;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.dto.common.PageRequestDTO;

@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "组织文件跨类型查找企划查询参数")
public class OrgFileProjectQueryDTO extends PageRequestDTO {

    @Size(max = 100, message = "搜索关键词长度不能超过 100 个字符")
    @Schema(description = "企划标题关键词，支持简繁体兼容匹配")
    private String keyword;

    @NotNull(message = "排序方式不能为空")
    @Schema(description = "排序方式，默认 RECENT_SUBMISSION")
    private ProjectLookupSort sortBy = ProjectLookupSort.RECENT_SUBMISSION;

    @NotNull(message = "排序方向不能为空")
    @Schema(description = "排序方向；省略时 NAME 默认 ASC，其余时间排序默认 DESC")
    private SortDirection orderDir = SortDirection.DESC;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @Schema(hidden = true)
    private boolean orderDirSpecified;

    public OrgFileProjectQueryDTO() {
        setPageSize(20);
    }

    public void setOrderDir(SortDirection orderDir) {
        this.orderDir = orderDir;
        this.orderDirSpecified = true;
    }

    public SortDirection resolveOrderDir() {
        if (orderDirSpecified) {
            return orderDir;
        }
        return sortBy == ProjectLookupSort.NAME ? SortDirection.ASC : SortDirection.DESC;
    }

    @Override
    @NotNull(message = "页码不能为空")
    public Integer getPageNum() {
        return super.getPageNum();
    }

    @Override
    @NotNull(message = "每页条数不能为空")
    public Integer getPageSize() {
        return super.getPageSize();
    }
}
