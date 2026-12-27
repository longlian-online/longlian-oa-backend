package online.longlian.app.usecase.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.infra.mail.InvalidMailRecipientException;
import online.longlian.app.infra.mail.MailMessage;
import online.longlian.app.infra.mail.SmtpMailClient;
import online.longlian.app.infra.outbox.OutboxPermanentException;
import online.longlian.app.infra.outbox.OutboxSkipException;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.bo.user.OrganizationEmailNotificationPreferenceBO;
import online.longlian.app.pojo.bo.user.UserEmailNotificationRecipientResultBO;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.service.user.UserService;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.OutboxMessageType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InboxGroupEmailOutboxHandlerTest {

    private static final LocalDateTime EXECUTE_TIME = LocalDateTime.of(2026, 12, 27, 23, 0);
    private static final String FROM = "notify@example.com";
    private static final String DISPLAY_NAME = "白箱";
    private static final String WEB_URL = "https://oa.example/";

    @Mock private NotificationSourceResolver sourceResolver;
    @Mock private UserService userService;
    @Mock private SmtpMailClient mailClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private InboxGroupEmailOutboxHandler handler;

    @BeforeEach
    void setUp() {
        handler = new InboxGroupEmailOutboxHandler(
                sourceResolver, userService, mailClient, objectMapper,
                new DefaultResourceLoader(), FROM, DISPLAY_NAME, WEB_URL, "");
    }

    @Test
    void shouldDeliverSharedToMailOnceWithSourceBasedLinkAndSingleSourceLookup() throws Exception {
        assertThat(handler.type()).isEqualTo(OutboxMessageType.INBOX_GROUP_EMAIL);

        when(userService.getEmailNotificationRecipients(List.of(10L, 20L, 30L, 40L))).thenReturn(Map.of(
                10L, new UserEmailNotificationRecipientResultBO(" admin1@example.com ", true),
                20L, new UserEmailNotificationRecipientResultBO("admin2@example.com", false), // 全局已关
                30L, new UserEmailNotificationRecipientResultBO("admin3@example.com", true),
                40L, new UserEmailNotificationRecipientResultBO("ADMIN1@example.com", true) // 同邮箱去重
        ));
        when(sourceResolver.resolve(any())).thenReturn(Map.of(
                101L, deletionResolved("小周", "ITEM", "第一章")));

        OutboxMessage msg = groupMessage(EmailGroupingPolicy.SHARED_TO, List.of(
                new InboxGroupEmailRecipient(10L, 101L),
                new InboxGroupEmailRecipient(20L, 102L),
                new InboxGroupEmailRecipient(30L, 103L),
                new InboxGroupEmailRecipient(40L, 104L)));

        handler.deliver(msg, EXECUTE_TIME);

        verify(userService, times(1)).getEmailNotificationRecipients(List.of(10L, 20L, 30L, 40L));
        verify(sourceResolver, times(1)).resolve(any());

        ArgumentCaptor<MailMessage> captor = ArgumentCaptor.forClass(MailMessage.class);
        verify(mailClient).send(captor.capture());
        MailMessage sent = captor.getValue();
        assertThat(sent.to()).containsExactly("admin1@example.com", "admin3@example.com");
        assertThat(sent.cc()).isEmpty();
        assertThat(sent.bcc()).isEmpty();
        assertThat(sent.subject()).isEqualTo("删除申请");

        String expectedLink = InboxEmailLink.groupHref(
                "https://oa.example", 8L, InboxNotificationKind.DELETION_REQUEST, 56L,
                "/dashboard/org-admin/deletion-requests");
        assertThat(sent.htmlBody())
                .contains("href=\"" + HtmlUtils.htmlEscape(expectedLink) + "\"")
                .doesNotContain("notificationId=");
    }

    @Test
    void shouldDeliverSharedBccMailAndDowngradeToPersonalLinkWhenOnlyOneRecipientRemains() throws Exception {
        // 1. SHARED_BCC 多人走 BCC
        when(userService.getEmailNotificationRecipients(List.of(10L, 20L))).thenReturn(Map.of(
                10L, new UserEmailNotificationRecipientResultBO("m1@example.com", true),
                20L, new UserEmailNotificationRecipientResultBO("m2@example.com", true)));
        when(sourceResolver.resolve(any())).thenReturn(Map.of(
                101L, deletionResolved("小周", "PROJECT", "作品A")));

        handler.deliver(groupMessage(EmailGroupingPolicy.SHARED_BCC, List.of(
                new InboxGroupEmailRecipient(10L, 101L),
                new InboxGroupEmailRecipient(20L, 102L))), EXECUTE_TIME);

        ArgumentCaptor<MailMessage> bccCaptor = ArgumentCaptor.forClass(MailMessage.class);
        verify(mailClient).send(bccCaptor.capture());
        assertThat(bccCaptor.getValue().to()).isEmpty();
        assertThat(bccCaptor.getValue().bcc()).containsExactly("m1@example.com", "m2@example.com");

        // 2. 过滤后仅剩 1 人开启开关 → 自动降级为带个人 notificationId=102 的单人 To 邮件
        when(userService.getEmailNotificationRecipients(List.of(10L, 20L))).thenReturn(Map.of(
                10L, new UserEmailNotificationRecipientResultBO("m1@example.com", true,
                        EnumSet.of(InboxNotificationKind.DELETION_REQUEST)),
                20L, new UserEmailNotificationRecipientResultBO("m2@example.com", true)));
        when(sourceResolver.resolve(any())).thenReturn(Map.of(
                102L, deletionResolved("小周", "PROJECT", "作品A")));

        handler.deliver(groupMessage(EmailGroupingPolicy.SHARED_BCC, List.of(
                new InboxGroupEmailRecipient(10L, 101L),
                new InboxGroupEmailRecipient(20L, 102L))), EXECUTE_TIME);

        ArgumentCaptor<MailMessage> singleCaptor = ArgumentCaptor.forClass(MailMessage.class);
        verify(mailClient, times(2)).send(singleCaptor.capture());
        MailMessage downgraded = singleCaptor.getAllValues().get(1);
        assertThat(downgraded.to()).containsExactly("m2@example.com");
        assertThat(downgraded.bcc()).isEmpty();
        assertThat(downgraded.htmlBody()).contains("notificationId=102");
    }

    @Test
    void shouldSkipWithoutResolvingSourceWhenAllRecipientsFilteredOutOrEmailsInvalid() throws Exception {
        when(userService.getEmailNotificationRecipients(List.of(10L, 20L, 30L))).thenReturn(Map.of(
                10L, new UserEmailNotificationRecipientResultBO("  ", true),
                20L, new UserEmailNotificationRecipientResultBO("m2@example.com", true,
                        java.util.Set.of(), Map.of(8L, new OrganizationEmailNotificationPreferenceBO(false, java.util.Set.of())))));

        OutboxMessage msg = groupMessage(EmailGroupingPolicy.SHARED_TO, List.of(
                new InboxGroupEmailRecipient(10L, 101L),
                new InboxGroupEmailRecipient(20L, 102L),
                new InboxGroupEmailRecipient(30L, 103L)));

        assertThatThrownBy(() -> handler.deliver(msg, EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class)
                .hasMessage("无有效收件人或均已关闭通知");
        verifyNoInteractions(sourceResolver, mailClient);

        // 所有收件人被 SMTP 判定无效地址时同样转为 OutboxSkipException 不重试
        when(userService.getEmailNotificationRecipients(List.of(10L, 20L))).thenReturn(Map.of(
                10L, new UserEmailNotificationRecipientResultBO("bad1@example.com", true),
                20L, new UserEmailNotificationRecipientResultBO("bad2@example.com", true)));
        when(sourceResolver.resolve(any())).thenReturn(Map.of(
                101L, deletionResolved("小周", "ITEM", "第一章")));
        doThrow(new InvalidMailRecipientException("invalidCount=2")).when(mailClient).send(any());

        OutboxMessage invalidMailMsg = groupMessage(EmailGroupingPolicy.SHARED_TO, List.of(
                new InboxGroupEmailRecipient(10L, 101L),
                new InboxGroupEmailRecipient(20L, 102L)));

        assertThatThrownBy(() -> handler.deliver(invalidMailMsg, EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class)
                .hasMessage("收件人邮箱地址无效");
    }

    @Test
    void shouldFailPermanentlyOnMalformedGroupPayloadsAndRejectInvalidGroupHref() {
        List<String> invalidPayloads = List.of(
                "{broken",
                "null",
                "{\"kind\":\"DELETION_REQUEST\",\"sourceId\":56,\"groupingPolicy\":\"SHARED_TO\",\"recipients\":[{\"userId\":1,\"notificationId\":10}]}",
                "{\"orgId\":8,\"sourceId\":56,\"groupingPolicy\":\"SHARED_TO\",\"recipients\":[{\"userId\":1,\"notificationId\":10}]}",
                "{\"orgId\":8,\"kind\":\"DELETION_REQUEST\",\"groupingPolicy\":\"SHARED_TO\",\"recipients\":[{\"userId\":1,\"notificationId\":10}]}",
                "{\"orgId\":8,\"kind\":\"DELETION_REQUEST\",\"sourceId\":56,\"recipients\":[{\"userId\":1,\"notificationId\":10}]}",
                "{\"orgId\":8,\"kind\":\"DELETION_REQUEST\",\"sourceId\":56,\"groupingPolicy\":\"INDIVIDUAL\",\"recipients\":[{\"userId\":1,\"notificationId\":10}]}",
                "{\"orgId\":8,\"kind\":\"DELETION_REQUEST\",\"sourceId\":56,\"groupingPolicy\":\"SHARED_TO\"}",
                "{\"orgId\":8,\"kind\":\"DELETION_REQUEST\",\"sourceId\":56,\"groupingPolicy\":\"SHARED_TO\",\"recipients\":[]}",
                "{\"orgId\":8,\"kind\":\"DELETION_REQUEST\",\"sourceId\":56,\"groupingPolicy\":\"SHARED_TO\",\"recipients\":[null]}",
                "{\"orgId\":8,\"kind\":\"DELETION_REQUEST\",\"sourceId\":56,\"groupingPolicy\":\"SHARED_TO\",\"recipients\":[{\"notificationId\":10}]}",
                "{\"orgId\":8,\"kind\":\"DELETION_REQUEST\",\"sourceId\":56,\"groupingPolicy\":\"SHARED_TO\",\"recipients\":[{\"userId\":1}]}");
        for (String raw : invalidPayloads) {
            assertThatThrownBy(() -> handler.deliver(OutboxMessage.builder().payload(raw).build(), EXECUTE_TIME))
                    .isInstanceOf(OutboxPermanentException.class)
                    .hasMessage("payload 无法解析");
        }
        verifyNoInteractions(userService, sourceResolver, mailClient);

        assertThatThrownBy(() -> InboxEmailLink.groupHref("https://oa.example", 8L, null, 56L, "/dashboard/a"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> InboxEmailLink.groupHref("https://oa.example", 8L,
                InboxNotificationKind.DELETION_REQUEST, 56L, null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> InboxEmailLink.groupHref("https://oa.example", 8L,
                InboxNotificationKind.DELETION_REQUEST, 56L, "/login"))
                .isInstanceOf(IllegalStateException.class);

        NotificationResolvedSourceBO unlabeled = new NotificationResolvedSourceBO(
                NotificationSourceResultBO.builder().build(), List.of(), " ", "正文", "/dashboard/a", null);
        assertThat(InboxEmailSourceSupport.resolveTitle(unlabeled, InboxNotificationKind.DELETION_REQUEST))
                .isEqualTo("删除申请");

        when(sourceResolver.resolve(any())).thenReturn(Map.of(
                101L, new NotificationResolvedSourceBO(
                        NotificationSourceResultBO.builder().build(), List.of(), "删除申请", " ", "/dashboard/a", null)));
        assertThatThrownBy(() -> InboxEmailSourceSupport.resolveRequired(
                sourceResolver, 8L, 101L, InboxNotificationKind.DELETION_REQUEST, 56L))
                .isInstanceOf(OutboxSkipException.class)
                .hasMessage("来源不可用");
    }

    private OutboxMessage groupMessage(EmailGroupingPolicy policy,
                                       List<InboxGroupEmailRecipient> entries) throws Exception {
        return OutboxMessage.builder()
                .id(1L)
                .type(OutboxMessageType.INBOX_GROUP_EMAIL)
                .payload(objectMapper.writeValueAsString(new InboxGroupEmailPayload(
                        8L, InboxNotificationKind.DELETION_REQUEST, 56L, policy, entries)))
                .build();
    }

    private static NotificationResolvedSourceBO deletionResolved(String requester, String targetType, String title) {
        NotificationSourceResultBO source = NotificationSourceResultBO.builder()
                .requesterName(requester)
                .targetType(targetType)
                .targetTitle(title)
                .build();
        return new NotificationResolvedSourceBO(
                source,
                List.of(),
                "删除申请",
                InboxEmailCopy.message(InboxNotificationKind.DELETION_REQUEST, source),
                "/dashboard/org-admin/deletion-requests",
                null);
    }
}
