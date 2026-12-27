package online.longlian.app.usecase.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.infra.mail.InvalidMailRecipientException;
import online.longlian.app.infra.mail.MailMessage;
import online.longlian.app.infra.mail.SmtpMailClient;
import online.longlian.app.pojo.bo.user.UserEmailNotificationRecipientResultBO;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceRefBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResolveParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.service.user.UserService;
import online.longlian.app.infra.outbox.OutboxHandler;
import online.longlian.app.infra.outbox.OutboxPermanentException;
import online.longlian.app.infra.outbox.OutboxSkipException;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.OutboxMessageType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;
import java.util.List;

@Component
public class InboxEmailOutboxHandler implements OutboxHandler {
    private static final String TEMPLATE = "classpath:templates/inbox-notification.html";

    private final NotificationSourceResolver sourceResolver;
    private final UserService userService;
    private final SmtpMailClient mailClient;
    private final ObjectMapper objectMapper;
    private final String fromEmail;
    private final String displayName;
    private final String webOrigin;
    private final String htmlTemplate;

    public InboxEmailOutboxHandler(NotificationSourceResolver sourceResolver, UserService userService,
                                   SmtpMailClient mailClient,
                                   ObjectMapper objectMapper, ResourceLoader resourceLoader,
                                   @Value("${spring.mail.username}") String fromEmail,
                                   @Value("${longlian.display-name}") String displayName,
                                   @Value("${longlian.web-url}") String webUrl,
                                   @Value("${longlian.inbox-notification-pixel-url:}") String inboxNotificationPixelUrl) {
        this.sourceResolver = sourceResolver;
        this.userService = userService;
        this.mailClient = mailClient;
        this.objectMapper = objectMapper;
        this.fromEmail = fromEmail;
        this.displayName = displayName;
        this.webOrigin = InboxEmailLink.origin(webUrl);
        this.htmlTemplate = InboxEmailTemplateSupport.loadAndPrepare(
                resourceLoader, TEMPLATE, displayName, inboxNotificationPixelUrl, "站内通知邮件模板缺失");
    }

    @Override
    public OutboxMessageType type() {
        return OutboxMessageType.INBOX_EMAIL;
    }

    @Override
    public void deliver(OutboxMessage message, LocalDateTime executeTime) {
        InboxEmailPayload payload = payload(message.getPayload());
        UserEmailNotificationRecipientResultBO recipient = userService.getEmailNotificationRecipient(payload.recipientUserId());
        if (recipient == null) {
            throw new OutboxSkipException("收件人不存在");
        }
        if (!recipient.isEmailNotificationsEnabled()) {
            throw new OutboxSkipException("收件人已关闭邮件通知");
        }
        if (recipient.rejectsKind(payload.kind())) {
            throw new OutboxSkipException("收件人已关闭该类型通知");
        }
        if (recipient.rejectsOrg(payload.orgId())) {
            throw new OutboxSkipException("收件人已关闭该组织邮件通知");
        }
        if (recipient.rejectsOrgKind(payload.orgId(), payload.kind())) {
            throw new OutboxSkipException("收件人已关闭该组织该类型通知");
        }
        String email = recipient.getEmail();
        if (email == null || email.trim().isEmpty()) {
            throw new OutboxSkipException("收件人未绑定邮箱");
        }
        NotificationResolvedSourceBO resolved = resolve(payload);
        String body = resolved.getMessage();
        String href = InboxEmailLink.href(webOrigin, payload.orgId(), resolved.getTargetPath(),
                payload.notificationId());
        String html = htmlTemplate.replace(InboxEmailLink.PLACEHOLDER, HtmlUtils.htmlEscape(href))
                .replace("${message}", HtmlUtils.htmlEscape(body));
        String title = StringUtils.hasText(resolved.getLabel()) ? resolved.getLabel() : payload.kind().getDesc();
        try {
            mailClient.send(MailMessage.single(fromEmail, displayName, email.trim(), title, html));
        } catch (InvalidMailRecipientException invalidEx) {
            throw new OutboxSkipException("收件人邮箱地址无效");
        }
    }

    private NotificationResolvedSourceBO resolve(InboxEmailPayload payload) {
        var resolved = sourceResolver.resolve(new NotificationSourceResolveParamsBO(payload.orgId(),
                List.of(new NotificationSourceRefBO(payload.notificationId(), payload.kind(), payload.sourceId()))));
        var match = resolved.get(payload.notificationId());
        NotificationSourceResultBO source = match == null ? null : match.getSource();
        boolean taskKind = payload.kind() == InboxNotificationKind.TASK_READY
                || payload.kind() == InboxNotificationKind.TASK_ASSIGNED
                || payload.kind() == InboxNotificationKind.TASK_REJECTED
                || payload.kind() == InboxNotificationKind.TASK_COMPLETED;
        if (match == null || source == null
                || (taskKind && source.getTaskSlot() == null)
                || (payload.kind() == InboxNotificationKind.TASK_REJECTED && source.getTaskInstanceId() == null)
                || !StringUtils.hasText(match.getMessage())
                || !StringUtils.hasText(match.getTargetPath())) {
            throw new OutboxSkipException("来源不可用");
        }
        return match;
    }

    private InboxEmailPayload payload(String json) {
        InboxEmailPayload payload;
        try {
            payload = objectMapper.readValue(json, InboxEmailPayload.class);
        } catch (JsonProcessingException exception) {
            throw new OutboxPermanentException("payload 无法解析");
        }
        if (payload.notificationId() == null || payload.orgId() == null || payload.recipientUserId() == null
                || payload.kind() == null || payload.sourceId() == null) {
            throw new OutboxPermanentException("payload 无法解析");
        }
        return payload;
    }
}
