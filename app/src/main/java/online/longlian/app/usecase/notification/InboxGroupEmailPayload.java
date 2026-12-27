package online.longlian.app.usecase.notification;

import online.longlian.common.enumeration.InboxNotificationKind;

import java.util.List;

record InboxGroupEmailPayload(
        Long orgId,
        InboxNotificationKind kind,
        Long sourceId,
        EmailGroupingPolicy groupingPolicy,
        List<InboxGroupEmailRecipient> recipients
) {
}
