package online.longlian.app.usecase.notification.impl;

import online.longlian.common.enumeration.InboxNotificationKind;

public record InboxEmailPayload(
        Long notificationId,
        Long orgId,
        Long recipientUserId,
        InboxNotificationKind kind,
        Long sourceId) {
}
