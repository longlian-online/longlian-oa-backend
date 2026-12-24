package online.longlian.app.pojo.dto.orgadmin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import online.longlian.app.common.enumeration.ProjectLookupSort;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.dto.common.PageRequestDTO;

@Data
@EqualsAndHashCode(callSuper = true)
public class OrgFileProjectQueryDTO extends PageRequestDTO {

    @Size(max = 100, message = "搜索关键词长度不能超过 100 个字符")
    private String keyword;

    @NotNull
    private ProjectLookupSort sortBy = ProjectLookupSort.RECENT_SUBMISSION;

    @NotNull
    private SortDirection orderDir = SortDirection.DESC;

    public OrgFileProjectQueryDTO() {
        setPageSize(20);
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
