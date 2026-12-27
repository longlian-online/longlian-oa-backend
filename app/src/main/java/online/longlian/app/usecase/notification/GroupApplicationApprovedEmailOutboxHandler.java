package online.longlian.app.usecase.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.infra.mail.InvalidMailRecipientException;
import online.longlian.app.infra.mail.MailMessage;
import online.longlian.app.infra.mail.SmtpMailClient;
import online.longlian.app.infra.outbox.OutboxHandler;
import online.longlian.app.infra.outbox.OutboxPermanentException;
import online.longlian.app.infra.outbox.OutboxSkipException;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.pojo.entity.User;
import online.longlian.common.enumeration.OutboxMessageType;
import online.longlian.common.enumeration.Status;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;

/**
 * 入组申请通过邮件 Outbox 消费处理器。不受个人页面通知开关限制，强制发送。
 */
@Component
public class GroupApplicationApprovedEmailOutboxHandler implements OutboxHandler {
    private static final String TEMPLATE = "classpath:templates/group-application-approved.html";
    private static final String SUBJECT = "入组申请已通过";

    private final OrganizationMapper organizationMapper;
    private final UserMapper userMapper;
    private final SmtpMailClient mailClient;
    private final ObjectMapper objectMapper;
    private final String fromEmail;
    private final String displayName;
    private final String dashboardUrl;
    private final String htmlTemplate;

    public GroupApplicationApprovedEmailOutboxHandler(
            OrganizationMapper organizationMapper,
            UserMapper userMapper,
            SmtpMailClient mailClient,
            ObjectMapper objectMapper,
            ResourceLoader resourceLoader,
            @Value("${spring.mail.username}") String fromEmail,
            @Value("${longlian.display-name}") String displayName,
            @Value("${longlian.web-url}") String webUrl,
            @Value("${longlian.inbox-notification-pixel-url:}") String inboxNotificationPixelUrl) {
        this.organizationMapper = organizationMapper;
        this.userMapper = userMapper;
        this.mailClient = mailClient;
        this.objectMapper = objectMapper;
        this.fromEmail = fromEmail;
        this.displayName = displayName;
        this.dashboardUrl = InboxEmailLink.origin(webUrl) + "/dashboard";
        this.htmlTemplate = InboxEmailTemplateSupport.loadAndPrepare(
                resourceLoader, TEMPLATE, displayName, inboxNotificationPixelUrl, "入组申请通过邮件模板缺失");
    }

    @Override
    public OutboxMessageType type() {
        return OutboxMessageType.GROUP_APPLICATION_APPROVED_EMAIL;
    }

    @Override
    public void deliver(OutboxMessage message, LocalDateTime executeTime) {
        GroupApplicationApprovedPayload payload = parsePayload(message.getPayload());
        Organization organization = organizationMapper.selectById(payload.orgId());
        if (organization == null || organization.getStatus() == Status.DISABLED) {
            throw new OutboxSkipException("组织不可用");
        }
        User user = userMapper.selectById(payload.userId());
        if (user == null || user.getStatus() == Status.DISABLED) {
            throw new OutboxSkipException("收件人不可用");
        }
        String email = user.getEmail();
        if (!StringUtils.hasText(email)) {
            throw new OutboxSkipException("收件人未绑定邮箱");
        }

        String orgName = StringUtils.hasText(organization.getName()) ? organization.getName().trim() : "组织";
        String body = "你加入「" + orgName + "」的入组申请已通过，现在可以前往工作台开始协作。";
        String html = htmlTemplate.replace(InboxEmailLink.PLACEHOLDER, HtmlUtils.htmlEscape(dashboardUrl))
                .replace("${message}", HtmlUtils.htmlEscape(body));
        try {
            mailClient.send(MailMessage.single(fromEmail, displayName, email.trim(), SUBJECT, html));
        } catch (InvalidMailRecipientException invalidEx) {
            throw new OutboxSkipException("收件人邮箱地址无效");
        }
    }

    private GroupApplicationApprovedPayload parsePayload(String json) {
        GroupApplicationApprovedPayload payload;
        try {
            payload = objectMapper.readValue(json, GroupApplicationApprovedPayload.class);
        } catch (JsonProcessingException exception) {
            throw new OutboxPermanentException("payload 无法解析");
        }
        if (payload.applicationId() == null || payload.orgId() == null || payload.userId() == null) {
            throw new OutboxPermanentException("payload 无法解析");
        }
        return payload;
    }
}
