package online.longlian.app.pojo.bo.project.workshop.blocker;

import online.longlian.app.common.enumeration.WorkshopBlockerType;

import java.time.LocalDateTime;

public record WorkshopBlockerSlotResultBO(
        Long instanceId,
        WorkshopBlockerType kind,
        String nodeName,
        Integer slotIndex,
        Integer slotTotal,
        Integer serialStep,
        Long assigneeId,
        String assigneeNickname,
        String assigneeAvatarUrl,
        LocalDateTime blockedSince,
        long staleHours,
        int staleDays,
        boolean wasRejected,
        LocalDateTime draftUpdatedAt
) {
}
