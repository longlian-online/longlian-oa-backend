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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 协作通知群发邮件（{@link OutboxMessageType#INBOX_GROUP_EMAIL}）Outbox 消费处理器。
 * <p>
 * 批量加载本分片候选收件人偏好并按四层串联开关过滤：
 * <ul>
 *   <li>过滤后 0 人可投递 → {@link OutboxSkipException} 终止为 {@code SKIPPED}；</li>
 *   <li>过滤后仅剩 1 人可投递 → 自动降级为携带个人 {@code notificationId} 的单人 {@code To} 邮件；</li>
 *   <li>过滤后 ≥ 2 人可投递 → 仅查询 1 次业务来源，携带 {@code kind + sourceId} 外链按 {@code SHARED_TO} 或 {@code SHARED_BCC} 合封投递。</li>
 * </ul>
 */
@Component
public class InboxGroupEmailOutboxHandler implements OutboxHandler {

    private final NotificationSourceResolver sourceResolver;
    private final UserService userService;
    private final SmtpMailClient mailClient;
    private final ObjectMapper objectMapper;
    private final String fromEmail;
    private final String displayName;
    private final String webOrigin;
    private final String htmlTemplate;

    public InboxGroupEmailOutboxHandler(NotificationSourceResolver sourceResolver,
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
                resourceLoader, InboxEmailOutboxHandler.TEMPLATE, displayName, inboxNotificationPixelUrl, "站内通知邮件模板缺失");
    }

    @Override
    public OutboxMessageType type() {
        return OutboxMessageType.INBOX_GROUP_EMAIL;
    }

    @Override
    public void deliver(OutboxMessage message, LocalDateTime executeTime) {
        InboxGroupEmailPayload payload = parsePayload(message.getPayload());
        List<Long> candidateUserIds = payload.recipients().stream()
                .map(InboxGroupEmailPayload.RecipientEntry::userId)
                .toList();
        Map<Long, UserEmailNotificationRecipientResultBO> recipientConfigs =
                userService.getEmailNotificationRecipients(candidateUserIds);

        List<DeliverableRecipient> deliverables = filterDeliverables(payload, recipientConfigs);
        if (deliverables.isEmpty()) {
            throw new OutboxSkipException("无有效收件人或均已关闭通知");
        }

        Long anchorNotificationId = deliverables.get(0).notificationId();
        NotificationResolvedSourceBO resolved = InboxEmailSourceSupport.resolveRequired(
                sourceResolver, payload.orgId(), anchorNotificationId, payload.kind(), payload.sourceId());
        String title = StringUtils.hasText(resolved.getLabel()) ? resolved.getLabel() : payload.kind().getDesc();

        MailMessage mailMessage = buildMailMessage(payload, deliverables, resolved, title);
        try {
            mailClient.send(mailMessage);
        } catch (InvalidMailRecipientException invalidEx) {
            throw new OutboxSkipException("收件人邮箱地址无效");
        }
    }

    private MailMessage buildMailMessage(InboxGroupEmailPayload payload,
                                         List<DeliverableRecipient> deliverables,
                                         NotificationResolvedSourceBO resolved,
                                         String title) {
        if (deliverables.size() == 1) {
            DeliverableRecipient sole = deliverables.get(0);
            String personalHref = InboxEmailLink.href(
                    webOrigin, payload.orgId(), resolved.getTargetPath(), sole.notificationId());
            String html = renderHtml(personalHref, resolved.getMessage());
            return MailMessage.single(fromEmail, displayName, sole.email(), title, html);
        }

        String groupHref = InboxEmailLink.groupHref(
                webOrigin, payload.orgId(), payload.kind(), payload.sourceId(), resolved.getTargetPath());
        String html = renderHtml(groupHref, resolved.getMessage());
        List<String> emails = deliverables.stream().map(DeliverableRecipient::email).toList();
        if (payload.groupingPolicy() == EmailGroupingPolicy.SHARED_BCC) {
            return MailMessage.ofBcc(fromEmail, displayName, emails, title, html);
        }
        return MailMessage.ofTo(fromEmail, displayName, emails, title, html);
    }

    private String renderHtml(String href, String body) {
        return htmlTemplate
                .replace(InboxEmailLink.PLACEHOLDER, HtmlUtils.htmlEscape(href))
                .replace("${message}", HtmlUtils.htmlEscape(body));
    }

    private static List<DeliverableRecipient> filterDeliverables(
            InboxGroupEmailPayload payload,
            Map<Long, UserEmailNotificationRecipientResultBO> configs) {
        List<DeliverableRecipient> kept = new ArrayList<>(payload.recipients().size());
        Set<String> seenLower = new HashSet<>();
        for (InboxGroupEmailPayload.RecipientEntry entry : payload.recipients()) {
            UserEmailNotificationRecipientResultBO config = configs == null ? null : configs.get(entry.userId());
            Optional<String> email = InboxEmailRecipientFilter.tryResolveDeliverableEmail(
                    config, payload.orgId(), payload.kind());
            if (email.isPresent() && seenLower.add(email.get().toLowerCase(Locale.ROOT))) {
                kept.add(new DeliverableRecipient(entry.notificationId(), email.get()));
            }
        }
        return kept;
    }

    private InboxGroupEmailPayload parsePayload(String json) {
        InboxGroupEmailPayload payload;
        try {
            payload = objectMapper.readValue(json, InboxGroupEmailPayload.class);
        } catch (JsonProcessingException exception) {
            throw new OutboxPermanentException("payload 无法解析");
        }
        if (payload == null
                || payload.orgId() == null
                || payload.kind() == null
                || payload.sourceId() == null
                || payload.groupingPolicy() == null
                || payload.groupingPolicy() == EmailGroupingPolicy.INDIVIDUAL
                || payload.recipients() == null
                || payload.recipients().isEmpty()) {
            throw new OutboxPermanentException("payload 无法解析");
        }
        for (InboxGroupEmailPayload.RecipientEntry item : payload.recipients()) {
            if (item == null || item.userId() == null || item.notificationId() == null) {
                throw new OutboxPermanentException("payload 无法解析");
            }
        }
        return payload;
    }

    private record DeliverableRecipient(Long notificationId, String email) {
    }
}
