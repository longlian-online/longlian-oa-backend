package online.longlian.app.pojo.bo.organization.file;

import lombok.Builder;
import lombok.Data;
import online.longlian.app.common.enumeration.OrgFileSort;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.common.enumeration.OrgFileView;

@Data
@Builder
public class OrgFileListParamsBO {
    private Long orgId;
    private OrgFileView view;
    private Long typeId;
    private Long projectId;
    private Long itemId;
    private Long taskId;
    private OrgFileSort sortBy;
    private SortDirection orderDir;
    private Integer pageNum;
    private Integer pageSize;
}
