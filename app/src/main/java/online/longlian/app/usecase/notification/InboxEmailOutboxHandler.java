package online.longlian.app.usecase.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.infra.mail.InvalidMailRecipientException;
import online.longlian.app.infra.mail.MailMessage;
import online.longlian.app.infra.mail.SmtpMailClient;
import online.longlian.app.infra.outbox.OutboxHandler;
import online.longlian.app.infra.outbox.OutboxPermanentException;
import online.longlian.app.infra.outbox.OutboxSkipException;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.user.UserEmailNotificationRecipientResultBO;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.service.user.UserService;
import online.longlian.common.enumeration.OutboxMessageType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;

@Component
public class InboxEmailOutboxHandler implements OutboxHandler {
    static final String TEMPLATE = "classpath:templates/inbox-notification.html";

    private final NotificationSourceResolver sourceResolver;
    private final UserService userService;
    private final SmtpMailClient mailClient;
    private final ObjectMapper objectMapper;
    private final String fromEmail;
    private final String displayName;
    private final String webOrigin;
    private final String htmlTemplate;

    public InboxEmailOutboxHandler(NotificationSourceResolver sourceResolver,
                                   UserService userService,
                                   SmtpMailClient mailClient,
                                   ObjectMapper objectMapper,
                                   ResourceLoader resourceLoader,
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
        UserEmailNotificationRecipientResultBO recipient =
                userService.getEmailNotificationRecipient(payload.recipientUserId());
        String email = InboxEmailRecipientFilter.requireDeliverableEmail(recipient, payload.orgId(), payload.kind());
        NotificationResolvedSourceBO resolved = InboxEmailSourceSupport.resolveRequired(
                sourceResolver, payload.orgId(), payload.notificationId(), payload.kind(), payload.sourceId());
        String href = InboxEmailLink.href(webOrigin, payload.orgId(), resolved.getTargetPath(), payload.notificationId());
        String html = htmlTemplate.replace(InboxEmailLink.PLACEHOLDER, HtmlUtils.htmlEscape(href))
                .replace("${message}", HtmlUtils.htmlEscape(resolved.getMessage()));
        String title = StringUtils.hasText(resolved.getLabel()) ? resolved.getLabel() : payload.kind().getDesc();
        try {
            mailClient.send(MailMessage.single(fromEmail, displayName, email, title, html));
        } catch (InvalidMailRecipientException invalidEx) {
            throw new OutboxSkipException("收件人邮箱地址无效");
        }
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
