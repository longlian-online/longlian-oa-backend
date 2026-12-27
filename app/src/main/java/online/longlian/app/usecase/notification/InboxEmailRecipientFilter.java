package online.longlian.app.usecase.notification;

import online.longlian.app.infra.outbox.OutboxSkipException;
import online.longlian.app.pojo.bo.user.UserEmailNotificationRecipientResultBO;
import online.longlian.common.enumeration.InboxNotificationKind;

import java.util.Optional;

/**
 * 协作通知邮件收件人四层串联开关与有效邮箱统一门控。
 */
final class InboxEmailRecipientFilter {

    private InboxEmailRecipientFilter() {
    }

    static String requireDeliverableEmail(UserEmailNotificationRecipientResultBO recipient,
                                          Long orgId, InboxNotificationKind kind) {
        if (recipient == null) {
            throw new OutboxSkipException("收件人不存在");
        }
        if (!recipient.isEmailNotificationsEnabled()) {
            throw new OutboxSkipException("收件人已关闭邮件通知");
        }
        if (recipient.rejectsKind(kind)) {
            throw new OutboxSkipException("收件人已关闭该类型通知");
        }
        if (recipient.rejectsOrg(orgId)) {
            throw new OutboxSkipException("收件人已关闭该组织邮件通知");
        }
        if (recipient.rejectsOrgKind(orgId, kind)) {
            throw new OutboxSkipException("收件人已关闭该组织该类型通知");
        }
        String email = recipient.getEmail();
        if (email == null || email.trim().isEmpty()) {
            throw new OutboxSkipException("收件人未绑定邮箱");
        }
        return email.trim();
    }

    static Optional<String> tryResolveDeliverableEmail(UserEmailNotificationRecipientResultBO recipient,
                                                       Long orgId, InboxNotificationKind kind) {
        if (recipient == null
                || !recipient.isEmailNotificationsEnabled()
                || recipient.rejectsKind(kind)
                || recipient.rejectsOrg(orgId)
                || recipient.rejectsOrgKind(orgId, kind)) {
            return Optional.empty();
        }
        String email = recipient.getEmail();
        if (email == null || email.trim().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(email.trim());
    }
}
