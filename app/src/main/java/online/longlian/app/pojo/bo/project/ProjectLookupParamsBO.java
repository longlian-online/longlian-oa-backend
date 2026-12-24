package online.longlian.app.pojo.bo.project;

import online.longlian.app.common.enumeration.ProjectLookupSort;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.bo.common.PageParamsBO;

public record ProjectLookupParamsBO(Long orgId, String keyword, ProjectLookupSort sortBy,
                                    SortDirection orderDir, PageParamsBO page) {
}
