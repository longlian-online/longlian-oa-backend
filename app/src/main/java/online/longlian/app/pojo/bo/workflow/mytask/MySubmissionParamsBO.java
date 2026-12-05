package online.longlian.app.pojo.bo.workflow.mytask;

import lombok.Builder;
import lombok.Getter;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.common.enumeration.TaskSubmissionStatus;

@Getter
@Builder
public class MySubmissionParamsBO {

    private final Long userId;
    private final Long orgId;
    private final TaskSubmissionStatus status;
    private final String keyword;
    private final SortDirection sortDirection;
    private final PageParamsBO page;
}
