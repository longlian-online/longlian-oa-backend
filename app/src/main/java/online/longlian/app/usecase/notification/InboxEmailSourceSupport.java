package online.longlian.app.usecase.notification;

import online.longlian.app.infra.outbox.OutboxSkipException;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceRefBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResolveParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 协作通知邮件业务来源单次解析与可用性校验辅助类。
 */
final class InboxEmailSourceSupport {

    private InboxEmailSourceSupport() {
    }

    static NotificationResolvedSourceBO resolveRequired(NotificationSourceResolver sourceResolver,
                                                        Long orgId,
                                                        Long refNotificationId,
                                                        InboxNotificationKind kind,
                                                        Long sourceId) {
        var resolved = sourceResolver.resolve(new NotificationSourceResolveParamsBO(
                orgId, List.of(new NotificationSourceRefBO(refNotificationId, kind, sourceId))));
        var match = resolved.get(refNotificationId);
        NotificationSourceResultBO source = match == null ? null : match.getSource();
        boolean taskKind = kind == InboxNotificationKind.TASK_READY
                || kind == InboxNotificationKind.TASK_ASSIGNED
                || kind == InboxNotificationKind.TASK_REJECTED
                || kind == InboxNotificationKind.TASK_COMPLETED;
        if (match == null || source == null
                || (taskKind && source.getTaskSlot() == null)
                || (kind == InboxNotificationKind.TASK_REJECTED && source.getTaskInstanceId() == null)
                || !StringUtils.hasText(match.getMessage())
                || !StringUtils.hasText(match.getTargetPath())) {
            throw new OutboxSkipException("来源不可用");
        }
        return match;
    }

    static String resolveTitle(NotificationResolvedSourceBO resolved, InboxNotificationKind kind) {
        return StringUtils.hasText(resolved.getLabel()) ? resolved.getLabel() : kind.getDesc();
    }
}
