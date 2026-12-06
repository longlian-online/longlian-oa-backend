package online.longlian.app.pojo.bo.project.workshop.blocker;

import java.util.List;

public record WorkshopBlockerPageResultBO(
        boolean canViewOrg,
        WorkshopBlockerSummaryBO summary,
        long total,
        List<WorkshopBlockerProjectResultBO> list
) {
}
