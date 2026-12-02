package online.longlian.app.usecase.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.common.util.MailUtil;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.springframework.util.FileCopyUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

@Component
public class InboxEmailOutboxHandler implements OutboxHandler {
    private static final Logger log = LoggerFactory.getLogger(InboxEmailOutboxHandler.class);
    private static final String TEMPLATE = "classpath:templates/inbox-notification.html";
    private static final Pattern INBOX_NOTIFICATION_PIXEL_URL = Pattern.compile(
            "^https://[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*(?::[0-9]{1,5})?(?:/[A-Za-z0-9._~/-]*)?$");

    private final NotificationSourceResolver sourceResolver;
    private final UserService userService;
    private final MailUtil mailUtil;
    private final ObjectMapper objectMapper;
    private final String fromEmail;
    private final String displayName;
    private final String webOrigin;
    private final String htmlTemplate;

    public InboxEmailOutboxHandler(NotificationSourceResolver sourceResolver, UserService userService, MailUtil mailUtil,
                                   ObjectMapper objectMapper, ResourceLoader resourceLoader,
                                   @Value("${spring.mail.username}") String fromEmail,
                                   @Value("${longlian.display-name}") String displayName,
                                   @Value("${longlian.web-url}") String webUrl,
                                   @Value("${longlian.inbox-notification-pixel-url:}") String inboxNotificationPixelUrl) {
        this.sourceResolver = sourceResolver;
        this.userService = userService;
        this.mailUtil = mailUtil;
        this.objectMapper = objectMapper;
        this.fromEmail = fromEmail;
        this.displayName = displayName;
        this.webOrigin = InboxEmailLink.origin(webUrl);
        String raw = load(resourceLoader).replace("${inboxNotificationPixel}", inboxNotificationPixel(inboxNotificationPixelUrl));
        int linkAt = raw.indexOf("${link}");
        if (linkAt < 0 || raw.indexOf("${link}", linkAt + "${link}".length()) >= 0) {
            throw new IllegalStateException("站内通知邮件模板缺失");
        }
        String withLink = raw.substring(0, linkAt) + InboxEmailLink.PLACEHOLDER
                + raw.substring(linkAt + "${link}".length());
        this.htmlTemplate = withLink.replace("${displayName}", HtmlUtils.htmlEscape(displayName));
    }

    private static String inboxNotificationPixel(String configured) {
        String url = configured == null ? "" : configured.trim();
        if (url.isEmpty()) {
            return "";
        }
        if (!INBOX_NOTIFICATION_PIXEL_URL.matcher(url).matches()) {
            log.warn("站内通知邮件像素地址无效，已跳过");
            return "";
        }
        return "<img src=\"" + HtmlUtils.htmlEscape(url)
                + "\" alt=\"\" width=\"1\" height=\"1\" style=\"display:block;width:1px;height:1px;border:0;\">";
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
        mailUtil.send(new MailUtil.SendParam(fromEmail, email.trim(), displayName, title, html));
    }

    private NotificationResolvedSourceBO resolve(InboxEmailPayload payload) {
        var resolved = sourceResolver.resolve(new NotificationSourceResolveParamsBO(payload.orgId(),
                List.of(new NotificationSourceRefBO(payload.notificationId(), payload.kind(), payload.sourceId()))));
        var match = resolved.get(payload.notificationId());
        NotificationSourceResultBO source = match == null ? null : match.getSource();
        boolean taskKind = payload.kind() == InboxNotificationKind.TASK_READY
                || payload.kind() == InboxNotificationKind.TASK_ASSIGNED
                || payload.kind() == InboxNotificationKind.TASK_REJECTED;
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

    private static String load(ResourceLoader resourceLoader) {
        Resource resource = resourceLoader.getResource(TEMPLATE);
        if (!resource.exists()) {
            throw new IllegalStateException("站内通知邮件模板缺失");
        }
        try {
            return new String(FileCopyUtils.copyToByteArray(resource.getInputStream()), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("站内通知邮件模板缺失", exception);
        }
    }
}
