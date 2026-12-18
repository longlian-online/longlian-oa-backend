package online.longlian.app.pojo.bo.project.workshop.blocker;

import lombok.Builder;
import lombok.Value;
import online.longlian.app.common.enumeration.WorkshopBlockerScope;
import online.longlian.app.common.enumeration.WorkshopBlockerSortBy;
import online.longlian.app.common.enumeration.WorkshopBlockerType;
import online.longlian.app.pojo.bo.common.PageParamsBO;

@Value
@Builder
public class WorkshopBlockerListParamsBO {
    Long userId;
    Long orgId;
    WorkshopBlockerScope scope;
    WorkshopBlockerType blockerType;
    Integer minStaleDays;
    Boolean onlyRejected;
    String projectType;
    Long typeId;
    Long assigneeId;
    String keyword;
    WorkshopBlockerSortBy sortBy;
    PageParamsBO page;
}
