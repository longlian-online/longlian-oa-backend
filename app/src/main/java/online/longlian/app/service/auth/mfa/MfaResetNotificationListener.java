package online.longlian.app.service.auth.mfa;

import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.enumeration.NotificationType;
import online.longlian.app.common.util.MailUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

/**
 * 异步发送 2FA 被管理员重置的安全通知邮件。
 */
@Slf4j
@Component
class MfaResetNotificationListener {

    private final MailUtil mailUtil;
    private final NotificationType notificationType;
    private final String fromEmail;
    private final String displayName;

    MfaResetNotificationListener(
            MailUtil mailUtil,
            @Value("${notify.type:NOOP}") NotificationType notificationType,
            @Value("${spring.mail.username:}") String fromEmail,
            @Value("${longlian.display-name:白箱}") String displayName) {
        this.mailUtil = mailUtil;
        this.notificationType = notificationType;
        this.fromEmail = fromEmail;
        this.displayName = displayName;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMfaReset(MfaResetNotificationEvent event) {
        if (notificationType != NotificationType.EMAIL
                || !StringUtils.hasText(fromEmail)
                || !StringUtils.hasText(event.email())) {
            return;
        }
        String escapedName = HtmlUtils.htmlEscape(displayName);
        String escapedUser = HtmlUtils.htmlEscape(event.username() == null ? "" : event.username());
        String escapedReason = HtmlUtils.htmlEscape(event.reason() == null ? "" : event.reason());
        String subject = displayName + " 安全通知：两步验证已重置";
        String body = "<p>您好，" + escapedUser + "：</p>"
                + "<p>您在「" + escapedName + "」的两步验证（2FA）已被系统管理员重置，当前所有设备的登录会话均已退出。</p>"
                + "<p>重置原因：" + escapedReason + "</p>"
                + "<p>如非本人申请，请尽快重新登录并修改密码、重新开启两步验证。</p>";
        try {
            mailUtil.send(new MailUtil.SendParam(fromEmail, event.email(), displayName, subject, body));
        } catch (RuntimeException exception) {
            log.warn("发送 2FA 重置安全通知邮件失败 | receiver={} | error={}", event.email(), exception.getMessage());
        }
    }
}
