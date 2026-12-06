package online.longlian.app.pojo.bo.project.workshop.blocker;

import java.util.List;

public record WorkshopBlockerProjectResultBO(
        Long projectId,
        String title,
        String typeName,
        String thumbnailUrl,
        Long leaderId,
        String leaderNickname,
        String leaderAvatarUrl,
        boolean mine,
        long maxStaleHours,
        int maxStaleDays,
        List<WorkshopBlockerItemResultBO> items
) {
}
