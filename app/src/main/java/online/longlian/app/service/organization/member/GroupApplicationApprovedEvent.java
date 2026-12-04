package online.longlian.app.service.organization.member;

import java.time.LocalDateTime;

/**
 * 入组申请审核通过事件（在审批事务内发布，用于驱动同事务 Outbox 落库）。
 */
public record GroupApplicationApprovedEvent(
        Long applicationId,
        Long orgId,
        Long userId,
        LocalDateTime approvedAt) {
}
