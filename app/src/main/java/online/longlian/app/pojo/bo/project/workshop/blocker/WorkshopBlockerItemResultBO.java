package online.longlian.app.pojo.bo.project.workshop.blocker;

import java.util.List;

public record WorkshopBlockerItemResultBO(
        Long itemId,
        String itemTitle,
        int stageIndex,
        int stageTotal,
        int stageCompletedCount,
        int stageNodeCount,
        boolean allCompleted,
        long maxStaleHours,
        int maxStaleDays,
        List<WorkshopBlockerSlotResultBO> slots
) {
}
