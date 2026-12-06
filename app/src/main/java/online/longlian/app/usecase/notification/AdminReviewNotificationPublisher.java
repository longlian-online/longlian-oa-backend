package online.longlian.app.usecase.notification;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.pojo.bo.notification.NotificationBatchCreateParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationCreateBO;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.rbac.OrgRbacService;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
public class AdminReviewNotificationPublisher {
    private final OrganizationMembershipService organizationMembershipService;
    private final OrgRbacService orgRbacService;
    private final InboxNotificationService inboxNotificationService;

    public void publish(Long orgId, InboxNotificationKind kind, Long sourceId, LocalDateTime createdAt) {
        if (sourceId == null) {
            throw new IllegalStateException("审核通知缺少来源");
        }
        List<Long> recipientUserIds = resolveRecipients(orgId, kind);
        List<NotificationCreateBO> notifications = recipientUserIds.stream()
                .map(userId -> new NotificationCreateBO(userId, kind, sourceId, sourceId, createdAt))
                .toList();
        inboxNotificationService.createBatch(new NotificationBatchCreateParamsBO(orgId, notifications));
    }

    private List<Long> resolveRecipients(Long orgId, InboxNotificationKind kind) {
        if (kind == InboxNotificationKind.JOIN_APPLICATION) {
            return orgRbacService.listEnabledMemberUserIdsWithPermission(orgId, OrgPermission.APPLICATIONS);
        }
        if (kind == InboxNotificationKind.DELETION_REQUEST) {
            return orgRbacService.listEnabledMemberUserIdsWithPermission(orgId, OrgPermission.DELETION_REQUESTS);
        }
        return organizationMembershipService.listEnabledAdministratorIds(orgId);
    }
}
