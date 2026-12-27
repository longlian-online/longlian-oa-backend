package online.longlian.app.usecase.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.infra.mail.MailMessage;
import online.longlian.app.infra.mail.SmtpMailClient;
import online.longlian.app.service.user.UserService;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResolveParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.bo.notification.NotificationTaskSlotBO;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.pojo.bo.user.OrganizationEmailNotificationPreferenceBO;
import online.longlian.app.pojo.bo.user.UserEmailNotificationRecipientResultBO;
import online.longlian.app.infra.outbox.OutboxPermanentException;
import online.longlian.app.infra.outbox.OutboxSkipException;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.OutboxMessageType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InboxEmailOutboxHandlerTest {
    private static final LocalDateTime EXECUTE_TIME = LocalDateTime.of(2026, 10, 23, 9, 0);
    private static final String DISPLAY_NAME = "龙联<OA>";
    private static final String FROM = "mailer@example.com";
    private static final String WEB = "https://oa.example/";

    @Mock NotificationSourceResolver resolver;
    @Mock UserService userService;
    @Mock SmtpMailClient mailUtil;
    InboxEmailOutboxHandler handler;
    final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        handler = handler(new DefaultResourceLoader(), DISPLAY_NAME);
        assertThat(handler.type()).isEqualTo(OutboxMessageType.INBOX_EMAIL);
    }

    @Test
    void shouldSendParallelSlotCopyWithEscapedTitleAndTrimmedRecipient() throws Exception {
        String message = "「企划<A> · 项目」的前置步骤已完成，你接取的「翻译 · 2/2」可以开始了。";
        when(resolver.resolve(any())).thenReturn(Map.of(9L, source("企划<A>", "项目",
                new NotificationTaskSlotBO("翻译", 2, 2, null))));
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(
                new UserEmailNotificationRecipientResultBO("  user@example.com  ", true));

        handler.deliver(message(InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME);

        ArgumentCaptor<NotificationSourceResolveParamsBO> params = ArgumentCaptor.forClass(NotificationSourceResolveParamsBO.class);
        verify(resolver).resolve(params.capture());
        assertThat(params.getValue().getOrgId()).isEqualTo(1L);
        assertThat(params.getValue().getSources()).singleElement().satisfies(ref -> {
            assertThat(ref.getNotificationId()).isEqualTo(9L);
            assertThat(ref.getKind()).isEqualTo(InboxNotificationKind.TASK_READY);
            assertThat(ref.getSourceId()).isEqualTo(202L);
        });
        MailMessage sent = sent();
        assertThat(sent.from()).isEqualTo(FROM);
        assertThat(sent.to()).containsExactly("user@example.com");
        assertThat(sent.fromPersonalName()).isEqualTo(DISPLAY_NAME);
        assertThat(sent.subject()).isEqualTo("可以开始");
        assertThat(sent.htmlBody()).contains("<title>协作通知</title>");
        assertThat(sent.htmlBody()).contains("本邮件由 " + HtmlUtils.htmlEscape(DISPLAY_NAME) + " 自动发送，请勿回复。");
        assertThat(sent.htmlBody()).doesNotContain("本邮件由 " + DISPLAY_NAME + " 自动发送");
        assertThat(sent.htmlBody().indexOf("你有一条新通知"))
                .isLessThan(sent.htmlBody().indexOf(HtmlUtils.htmlEscape(DISPLAY_NAME)));
        assertThat(sent.htmlBody()).contains("<p>" + HtmlUtils.htmlEscape(message) + "</p>");
        assertThat(sent.htmlBody()).contains("href=\"" + HtmlUtils.htmlEscape(link(InboxNotificationKind.TASK_READY, 202L)) + "\"");
        assertThat(sent.htmlBody()).doesNotContain("企划<A>");
        assertThat(InboxEmailCopy.message(InboxNotificationKind.TASK_READY, new NotificationSourceResultBO(
                1L, "企划<A>", 7L, "项目", new NotificationTaskSlotBO("翻译", 2, 2, null)))).isEqualTo(message);
    }

    @Test
    void shouldSendCrossStageAndCompletionSentences() throws Exception {
        String ready = "「企划 · 项目」的前置步骤已完成，你接取的「翻译（第 2 步）」可以开始了。";
        when(resolver.resolve(any())).thenReturn(Map.of(9L, source("企划", "项目",
                new NotificationTaskSlotBO("翻译", 1, 1, 2))));
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());
        handler.deliver(message(InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME);
        assertThat(sent().htmlBody()).contains(HtmlUtils.htmlEscape(ready));
        assertThat(sent().subject()).isEqualTo("可以开始");
        assertThat(InboxEmailCopy.slotLabel(new NotificationTaskSlotBO("翻译", 1, 1, 0))).isEqualTo("翻译");

        when(resolver.resolve(any())).thenReturn(Map.of(9L, source("企划", "项目", null)));
        handler.deliver(message(InboxNotificationKind.ITEM_COMPLETED, 100L), EXECUTE_TIME);
        String completed = "「企划 · 项目」的全部任务已完成。";
        assertThat(sent().htmlBody()).contains(HtmlUtils.htmlEscape(completed));
        assertThat(sent().htmlBody()).contains("href=\"" + HtmlUtils.htmlEscape(link(InboxNotificationKind.ITEM_COMPLETED, 100L)) + "\"");
        assertThat(sent().htmlBody()).doesNotContain("taskInstanceId");
        assertThat(sent().subject()).isEqualTo("项目完成");
        assertThat(InboxEmailCopy.message(InboxNotificationKind.ITEM_COMPLETED,
                new NotificationSourceResultBO(1L, "企划", 7L, "项目", null))).isEqualTo(completed);

        when(resolver.resolve(any())).thenReturn(Map.of(9L, resolved(InboxNotificationKind.PROJECT_LEADER_TRANSFERRED,
                NotificationSourceResultBO.builder().projectId(1L).projectTitle("企划").build(), 1L)));
        handler.deliver(message(InboxNotificationKind.PROJECT_LEADER_TRANSFERRED, 1L), EXECUTE_TIME);
        String transferred = "你已成为企划「企划」的负责人。";
        assertThat(sent().htmlBody()).contains(HtmlUtils.htmlEscape(transferred));
        assertThat(sent().htmlBody()).contains("href=\"" + HtmlUtils.htmlEscape(
                InboxEmailLink.href("https://oa.example", 1L, "/dashboard/planning/1", 9L)) + "\"");
        assertThat(sent().subject()).isEqualTo("负责人转移");
    }

    @Test
    void shouldSendAssignmentCopyToAssignee() throws Exception {
        String assigned = "「企划 · 项目」的「翻译 · 2/2」已分配给你，无需手动领取。";
        when(resolver.resolve(any())).thenReturn(Map.of(9L, resolved(InboxNotificationKind.TASK_ASSIGNED,
                new NotificationSourceResultBO(1L, "企划", 7L, "项目",
                        new NotificationTaskSlotBO("翻译", 2, 2, null)), 202L)));
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());

        handler.deliver(message(InboxNotificationKind.TASK_ASSIGNED, 202L), EXECUTE_TIME);

        assertThat(sent().htmlBody()).contains(HtmlUtils.htmlEscape(assigned));
        assertThat(sent().htmlBody()).contains("href=\"" + HtmlUtils.htmlEscape(link(InboxNotificationKind.TASK_ASSIGNED, 202L)) + "\"");
        assertThat(sent().subject()).isEqualTo("任务分配");
        assertThat(InboxEmailCopy.message(InboxNotificationKind.TASK_ASSIGNED, new NotificationSourceResultBO(
                1L, "企划", 7L, "项目", new NotificationTaskSlotBO("翻译", 2, 2, null)))).isEqualTo(assigned);
    }

    @Test
    void shouldSendTaskCompletedCopyToPlanningLeader() throws Exception {
        String completed = "「企划 · 项目」的「翻译 · 2/2」已完成。";
        NotificationSourceResultBO source = new NotificationSourceResultBO(1L, "企划", 7L, "项目",
                new NotificationTaskSlotBO("翻译", 2, 2, null));
        when(resolver.resolve(any())).thenReturn(Map.of(9L, resolved(InboxNotificationKind.TASK_COMPLETED, source, 202L)));
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());

        handler.deliver(message(InboxNotificationKind.TASK_COMPLETED, 202L), EXECUTE_TIME);

        assertThat(sent().htmlBody()).contains(HtmlUtils.htmlEscape(completed));
        assertThat(sent().htmlBody()).contains("href=\"" + HtmlUtils.htmlEscape(link(InboxNotificationKind.TASK_COMPLETED, 202L)) + "\"");
        assertThat(sent().subject()).isEqualTo("任务完成");
        assertThat(InboxEmailCopy.message(InboxNotificationKind.TASK_COMPLETED, source)).isEqualTo(completed);
    }

    @Test
    void shouldSendRejectionCopyWithCommentAndTaskInstanceLink() throws Exception {
        String rejected = "「企划 · 项目」的「翻译 · 2/2」被打回，请修改后重新提交。打回意见：第三页缺图";
        NotificationSourceResultBO source = NotificationSourceResultBO.builder()
                .projectId(1L).projectTitle("企划").itemId(7L).itemTitle("项目")
                .taskSlot(new NotificationTaskSlotBO("翻译", 2, 2, null))
                .taskInstanceId(303L).reviewComment("第三页缺图").build();
        when(resolver.resolve(any())).thenReturn(Map.of(9L, resolved(InboxNotificationKind.TASK_REJECTED, source, 202L)));
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());

        handler.deliver(message(InboxNotificationKind.TASK_REJECTED, 202L), EXECUTE_TIME);

        assertThat(sent().htmlBody()).contains(HtmlUtils.htmlEscape(rejected));
        assertThat(sent().htmlBody()).contains("href=\"" + HtmlUtils.htmlEscape(
                InboxEmailLink.href("https://oa.example", 1L, "/dashboard/planning/1/items/7?taskInstanceId=303", 9L)) + "\"");
        assertThat(sent().subject()).isEqualTo("任务打回");
        assertThat(InboxEmailCopy.message(InboxNotificationKind.TASK_REJECTED, source)).isEqualTo(rejected);
    }

    @Test
    void shouldOmitBlankRejectionCommentAndEscapeComment() throws Exception {
        NotificationSourceResultBO blank = NotificationSourceResultBO.builder()
                .projectId(1L).projectTitle("企划").itemId(7L).itemTitle("项目")
                .taskSlot(new NotificationTaskSlotBO("翻译", 1, 1, null)).taskInstanceId(303L)
                .reviewComment("  ").build();
        when(resolver.resolve(any())).thenReturn(Map.of(9L, resolved(InboxNotificationKind.TASK_REJECTED, blank, 202L)));
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());
        handler.deliver(message(InboxNotificationKind.TASK_REJECTED, 202L), EXECUTE_TIME);
        assertThat(sent().htmlBody()).contains(HtmlUtils.htmlEscape("「企划 · 项目」的「翻译」被打回，请修改后重新提交。"));
        assertThat(sent().htmlBody()).doesNotContain("打回意见");

        NotificationSourceResultBO escaped = NotificationSourceResultBO.builder()
                .projectId(1L).projectTitle("企划").itemId(7L).itemTitle("项目")
                .taskSlot(new NotificationTaskSlotBO("翻译", 1, 1, null)).taskInstanceId(303L)
                .reviewComment("<b>改</b>").build();
        when(resolver.resolve(any())).thenReturn(Map.of(9L, resolved(InboxNotificationKind.TASK_REJECTED, escaped, 202L)));
        handler.deliver(message(InboxNotificationKind.TASK_REJECTED, 202L), EXECUTE_TIME);
        assertThat(sent().htmlBody()).contains(HtmlUtils.htmlEscape("打回意见：<b>改</b>"));
        assertThat(sent().htmlBody()).doesNotContain("<b>改</b>");
    }

    @Test
    void shouldSkipRejectionWhenTaskInstanceOrSlotMissing() {
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());
        NotificationSourceResultBO noInstance = NotificationSourceResultBO.builder()
                .projectId(1L).projectTitle("企划").itemId(7L).itemTitle("项目")
                .taskSlot(new NotificationTaskSlotBO("翻译", 1, 1, null)).build();
        when(resolver.resolve(any())).thenReturn(Map.of(9L, new NotificationResolvedSourceBO(noInstance, List.of())));
        assertThatThrownBy(() -> handler.deliver(message(InboxNotificationKind.TASK_REJECTED, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("来源不可用");

        NotificationSourceResultBO noSlot = NotificationSourceResultBO.builder()
                .projectId(1L).projectTitle("企划").itemId(7L).itemTitle("项目").taskInstanceId(303L).build();
        when(resolver.resolve(any())).thenReturn(Map.of(9L, new NotificationResolvedSourceBO(noSlot, List.of())));
        assertThatThrownBy(() -> handler.deliver(message(InboxNotificationKind.TASK_REJECTED, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("来源不可用");
        verifyNoInteractions(mailUtil);
    }

    @Test
    void shouldRejectUnknownDeletionTargetAndMissingRejectedTaskInstanceLink() {
        NotificationSourceResultBO unknownTarget = NotificationSourceResultBO.builder()
                .requesterName("管理员").targetType("UNKNOWN").targetTitle("第一章").build();
        assertThatThrownBy(() -> InboxEmailCopy.message(InboxNotificationKind.DELETION_REQUEST, unknownTarget))
                .isInstanceOf(IllegalStateException.class).hasMessage("来源不可用");

        NotificationSourceResultBO noInstance = NotificationSourceResultBO.builder()
                .projectId(1L).projectTitle("企划").itemId(7L).itemTitle("项目")
                .taskSlot(new NotificationTaskSlotBO("翻译", 1, 1, null)).build();
        assertThatThrownBy(() -> InboxEmailLink.href("https://oa.example", InboxNotificationKind.TASK_REJECTED,
                1L, noInstance, 202L, 9L)).isInstanceOf(IllegalStateException.class).hasMessage("来源不可用");

        NotificationSourceResultBO nullComment = NotificationSourceResultBO.builder()
                .projectId(1L).projectTitle("企划").itemId(7L).itemTitle("项目")
                .taskSlot(new NotificationTaskSlotBO("翻译", 1, 1, null)).taskInstanceId(303L).build();
        assertThat(InboxEmailCopy.message(InboxNotificationKind.TASK_REJECTED, nullComment))
                .isEqualTo("「企划 · 项目」的「翻译」被打回，请修改后重新提交。");
    }

    @Test
    void shouldSendJoinAndDeletionReviewCopyToAdministrators() throws Exception {
        String joined = "「小周」申请加入组织。";
        when(resolver.resolve(any())).thenReturn(Map.of(9L, resolved(InboxNotificationKind.JOIN_APPLICATION,
                NotificationSourceResultBO.builder().applicantName("小周").build(), 77L)));
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());
        handler.deliver(message(InboxNotificationKind.JOIN_APPLICATION, 77L), EXECUTE_TIME);
        assertThat(sent().htmlBody()).contains(HtmlUtils.htmlEscape(joined));
        assertThat(sent().htmlBody()).contains("href=\"" + HtmlUtils.htmlEscape(
                InboxEmailLink.href("https://oa.example", 1L, "/dashboard/org-admin/applications", 9L)) + "\"");
        assertThat(sent().subject()).isEqualTo("入组申请");

        String deleted = "「管理员」申请删除项目「第一章」。";
        when(resolver.resolve(any())).thenReturn(Map.of(9L, resolved(InboxNotificationKind.DELETION_REQUEST,
                NotificationSourceResultBO.builder().requesterName("管理员").targetType("ITEM")
                        .targetTitle("第一章").build(), 56L)));
        handler.deliver(message(InboxNotificationKind.DELETION_REQUEST, 56L), EXECUTE_TIME);
        assertThat(sent().htmlBody()).contains(HtmlUtils.htmlEscape(deleted));
        assertThat(sent().htmlBody()).contains("href=\"" + HtmlUtils.htmlEscape(
                InboxEmailLink.href("https://oa.example", 1L, "/dashboard/org-admin/deletion-requests", 9L)) + "\"");
        assertThat(sent().subject()).isEqualTo("删除申请");
        assertThat(InboxEmailCopy.message(InboxNotificationKind.DELETION_REQUEST, NotificationSourceResultBO.builder()
                .requesterName("管理员").targetType("PROJECT").targetTitle("作品").build()))
                .isEqualTo("「管理员」申请删除企划「作品」。");
    }




    @Test
    void shouldNotRescanPlaceholdersInsertedByDisplayNameOrMessage() throws Exception {
        InboxEmailOutboxHandler named = handler(new DefaultResourceLoader(), "名${displayName}");
        when(resolver.resolve(any())).thenReturn(Map.of(9L, source("企划${message}", "项目${displayName}", null)));
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());

        named.deliver(message(InboxNotificationKind.ITEM_COMPLETED, 100L), EXECUTE_TIME);

        MailMessage sent = sent();
        assertThat(sent.htmlBody()).contains("本邮件由 名${displayName} 自动发送，请勿回复。");
        assertThat(sent.htmlBody()).contains("企划${message}");
        assertThat(sent.htmlBody()).contains("项目${displayName}");
        assertThat(sent.htmlBody()).doesNotContain("名名");
    }

    @Test
    void shouldSkipBlankEmailMissingUserAndUnavailableSourceWithoutSending() {
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(
                new UserEmailNotificationRecipientResultBO(null, true),
                new UserEmailNotificationRecipientResultBO("", true),
                new UserEmailNotificationRecipientResultBO("  ", true));
        assertThatThrownBy(() -> handler.deliver(message(InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("收件人未绑定邮箱");
        assertThatThrownBy(() -> handler.deliver(message(InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("收件人未绑定邮箱");
        assertThatThrownBy(() -> handler.deliver(message(InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("收件人未绑定邮箱");

        when(userService.getEmailNotificationRecipient(4L)).thenReturn(null);
        assertThatThrownBy(() -> handler.deliver(message(InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("收件人不存在");

        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());
        when(resolver.resolve(any())).thenReturn(Map.of(9L, new NotificationResolvedSourceBO(null, List.of())));
        assertThatThrownBy(() -> handler.deliver(message(InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("来源不可用");
        verifyNoInteractions(mailUtil);

        when(resolver.resolve(any())).thenReturn(Map.of(9L, source("企划", "项目",
                new NotificationTaskSlotBO("翻译", 1, 1, null))));
        org.mockito.Mockito.doThrow(new online.longlian.app.infra.mail.InvalidMailRecipientException("invalidCount=1"))
                .when(mailUtil).send(any());
        assertThatThrownBy(() -> handler.deliver(message(InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("收件人邮箱地址无效");
    }

    @Test
    void shouldSkipMailWhenRecipientDisabledThatKind() {
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(
                new UserEmailNotificationRecipientResultBO("user@example.com", true,
                        java.util.EnumSet.of(InboxNotificationKind.TASK_READY)));

        assertThatThrownBy(() -> handler.deliver(message(InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("收件人已关闭该类型通知");
        verifyNoInteractions(resolver, mailUtil);
    }

    @ParameterizedTest
    @EnumSource(InboxNotificationKind.class)
    void shouldSkipBothNotificationKindsWhenEmailNotificationsAreDisabled(InboxNotificationKind kind) {
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(
                new UserEmailNotificationRecipientResultBO("user@example.com", false));

        assertThatThrownBy(() -> handler.deliver(message(kind, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class);
        verifyNoInteractions(resolver, mailUtil);
    }

    @Test
    void shouldEnforceFourLevelGateOrderForEmailNotificationPreferences() {
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(
                new UserEmailNotificationRecipientResultBO("user@example.com", false,
                        java.util.EnumSet.of(InboxNotificationKind.TASK_READY),
                        Map.of(1L, new OrganizationEmailNotificationPreferenceBO(
                                false, java.util.EnumSet.of(InboxNotificationKind.TASK_READY)))));
        assertThatThrownBy(() -> handler.deliver(message(1L, InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("收件人已关闭邮件通知");

        when(userService.getEmailNotificationRecipient(4L)).thenReturn(
                new UserEmailNotificationRecipientResultBO("user@example.com", true,
                        java.util.EnumSet.of(InboxNotificationKind.TASK_READY),
                        Map.of(1L, new OrganizationEmailNotificationPreferenceBO(
                                false, java.util.EnumSet.of(InboxNotificationKind.TASK_READY)))));
        assertThatThrownBy(() -> handler.deliver(message(1L, InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("收件人已关闭该类型通知");

        when(userService.getEmailNotificationRecipient(4L)).thenReturn(
                new UserEmailNotificationRecipientResultBO("user@example.com", true, java.util.Set.of(),
                        Map.of(1L, new OrganizationEmailNotificationPreferenceBO(
                                false, java.util.EnumSet.of(InboxNotificationKind.TASK_READY)))));
        assertThatThrownBy(() -> handler.deliver(message(1L, InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("收件人已关闭该组织邮件通知");

        verifyNoInteractions(resolver, mailUtil);
    }

    @Test
    void shouldSkipMailWhenOrganizationDisablesKindWithoutAffectingOtherOrganizations() throws Exception {
        var recipient = new UserEmailNotificationRecipientResultBO("user@example.com", true, java.util.Set.of(),
                Map.of(1L, new OrganizationEmailNotificationPreferenceBO(
                        true, java.util.EnumSet.of(InboxNotificationKind.TASK_READY))));
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient);

        assertThatThrownBy(() -> handler.deliver(message(1L, InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("收件人已关闭该组织该类型通知");
        verifyNoInteractions(resolver, mailUtil);

        when(resolver.resolve(any())).thenReturn(Map.of(9L, source("企划", "项目",
                new NotificationTaskSlotBO("翻译", 1, 1, null))));
        handler.deliver(message(2L, InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME);
        assertThat(sent().to()).containsExactly("user@example.com");
    }

    @Test
    void shouldSkipTaskReadyWhenSlotIsMissing() {
        when(resolver.resolve(any())).thenReturn(Map.of(9L, source("企划", "项目", null)));
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());
        assertThatThrownBy(() -> handler.deliver(message(InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("来源不可用");
        verifyNoInteractions(mailUtil);
    }

    @Test
    void shouldRejectUnreadablePayload() {
        OutboxMessage message = OutboxMessage.builder().payload("{").build();
        assertThatThrownBy(() -> handler.deliver(message, EXECUTE_TIME))
                .isInstanceOf(OutboxPermanentException.class).hasMessage("payload 无法解析");
        message.setPayload("{\"notificationId\":9}");
        assertThatThrownBy(() -> handler.deliver(message, EXECUTE_TIME))
                .isInstanceOf(OutboxPermanentException.class).hasMessage("payload 无法解析");
        verifyNoInteractions(resolver, userService, mailUtil);
    }

    @Test
    void shouldRejectEachMissingPayloadField() {
        List<String> payloads = List.of(
                "{\"orgId\":1,\"recipientUserId\":4,\"kind\":\"TASK_READY\",\"sourceId\":202}",
                "{\"notificationId\":9,\"recipientUserId\":4,\"kind\":\"TASK_READY\",\"sourceId\":202}",
                "{\"notificationId\":9,\"orgId\":1,\"kind\":\"TASK_READY\",\"sourceId\":202}",
                "{\"notificationId\":9,\"orgId\":1,\"recipientUserId\":4,\"sourceId\":202}",
                "{\"notificationId\":9,\"orgId\":1,\"recipientUserId\":4,\"kind\":\"TASK_READY\"}");
        for (String payload : payloads) {
            assertThatThrownBy(() -> handler.deliver(OutboxMessage.builder().payload(payload).build(), EXECUTE_TIME))
                    .isInstanceOf(OutboxPermanentException.class).hasMessage("payload 无法解析");
        }
        verifyNoInteractions(mailUtil);
    }

    @Test
    void shouldSkipWhenResolvedSourceIsAbsent() {
        when(resolver.resolve(any())).thenReturn(Map.of());
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());
        assertThatThrownBy(() -> handler.deliver(message(InboxNotificationKind.TASK_READY, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("来源不可用");
        verifyNoInteractions(mailUtil);
    }

    @Test
    void shouldFailConstructionWhenTemplateIsMissing() {
        assertThatThrownBy(() -> handler(new DefaultResourceLoader() {
            @Override
            public org.springframework.core.io.Resource getResource(String location) {
                return new ClassPathResource("templates/missing-inbox-notification.html");
            }
        }, DISPLAY_NAME)).isInstanceOf(IllegalStateException.class).hasMessage("站内通知邮件模板缺失");
    }

    @Test
    void shouldFailConstructionWhenTemplateCannotBeRead() {
        assertThatThrownBy(() -> handler(new DefaultResourceLoader() {
            @Override
            public org.springframework.core.io.Resource getResource(String location) {
                return new ClassPathResource("templates/inbox-notification.html") {
                    @Override
                    public java.io.InputStream getInputStream() throws java.io.IOException {
                        throw new java.io.IOException("boom");
                    }
                };
            }
        }, DISPLAY_NAME)).isInstanceOf(IllegalStateException.class)
                .hasMessage("站内通知邮件模板缺失")
                .hasCauseInstanceOf(java.io.IOException.class);
    }
    @Test
    void shouldRejectWebUrlThatIsNotAnOrigin() {
        assertThatThrownBy(() -> handler(new DefaultResourceLoader(), DISPLAY_NAME, " "))
                .isInstanceOf(IllegalStateException.class).hasMessage("longlian.web-url 无效");
        assertThatThrownBy(() -> handler(new DefaultResourceLoader(), DISPLAY_NAME, "${web-url}"))
                .isInstanceOf(IllegalStateException.class).hasMessage("longlian.web-url 无效");
        assertThatThrownBy(() -> handler(new DefaultResourceLoader(), DISPLAY_NAME, "http://["))
                .isInstanceOf(IllegalStateException.class).hasMessage("longlian.web-url 无效");
        assertThatThrownBy(() -> handler(new DefaultResourceLoader(), DISPLAY_NAME, "https://user:secret@oa.example/app?x=1"))
                .isInstanceOf(IllegalStateException.class).hasMessage("longlian.web-url 无效");
    }

    @Test
    void shouldRejectInvalidTemplatePlaceholdersAndUnavailableTaskSource() throws Exception {
        assertThatThrownBy(() -> handler(inlineTemplate("<html>${displayName}</html>"), DISPLAY_NAME))
                .isInstanceOf(IllegalStateException.class).hasMessage("站内通知邮件模板缺失");
        assertThatThrownBy(() -> handler(inlineTemplate("<html>${link}</html>${link}"), DISPLAY_NAME))
                .isInstanceOf(IllegalStateException.class).hasMessage("站内通知邮件模板缺失");

        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());
        when(resolver.resolve(any())).thenReturn(Map.of(9L, new NotificationResolvedSourceBO(
                new NotificationSourceResultBO(null, "企划", null, "项目", new NotificationTaskSlotBO("翻译", 1, 1, null)),
                List.of(), "任务分配", "消息", null, null)));
        assertThatThrownBy(() -> handler.deliver(message(InboxNotificationKind.TASK_ASSIGNED, 202L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class).hasMessage("来源不可用");

        assertThatThrownBy(() -> InboxEmailLink.href("https://oa.example", 1L, "https://evil.example", 9L))
                .isInstanceOf(IllegalStateException.class).hasMessage("来源不可用");
    }

    private static org.springframework.core.io.ResourceLoader inlineTemplate(String html) {
        return new DefaultResourceLoader() {
            @Override
            public org.springframework.core.io.Resource getResource(String location) {
                return new org.springframework.core.io.ByteArrayResource(html.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        };
    }

    @Test
    void shouldOmitInboxNotificationPixelWhenUnset() throws Exception {
        when(resolver.resolve(any())).thenReturn(Map.of(9L, source("企划", "项目", null)));
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());

        handler.deliver(message(InboxNotificationKind.ITEM_COMPLETED, 100L), EXECUTE_TIME);

        assertThat(sent().htmlBody()).doesNotContain("${inboxNotificationPixel}").doesNotContain("umami.longlian.online");
    }

    @Test
    void shouldInsertConfiguredInboxNotificationPixel() throws Exception {
        InboxEmailOutboxHandler tracked = handler(new DefaultResourceLoader(), "${inboxNotificationPixel}", WEB,
                "  https://umami.longlian.online/p/tJgx6dhuK  ");
        when(resolver.resolve(any())).thenReturn(Map.of(9L, source("企划", "项目", null)));
        when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());

        tracked.deliver(message(InboxNotificationKind.ITEM_COMPLETED, 100L), EXECUTE_TIME);

        String content = sent().htmlBody();
        assertThat(content).contains(
                "<img src=\"https://umami.longlian.online/p/tJgx6dhuK\" alt=\"\" width=\"1\" height=\"1\" style=\"display:block;width:1px;height:1px;border:0;\">");
        assertThat(content).contains("本邮件由 ${inboxNotificationPixel} 自动发送，请勿回复。");
    }

    @Test
    void shouldOmitUnsafeInboxNotificationPixelUrl() throws Exception {
        for (String pixelUrl : List.of("http://umami.example/p/a", "https://umami.example/p/a\"><script>")) {
            InboxEmailOutboxHandler tracked = handler(new DefaultResourceLoader(), DISPLAY_NAME, WEB, pixelUrl);
            when(resolver.resolve(any())).thenReturn(Map.of(9L, source("企划", "项目", null)));
            when(userService.getEmailNotificationRecipient(4L)).thenReturn(recipient());

            tracked.deliver(message(InboxNotificationKind.ITEM_COMPLETED, 100L), EXECUTE_TIME);

            assertThat(sent().htmlBody()).doesNotContain("umami.example").doesNotContain("${inboxNotificationPixel}");
        }
    }

    private InboxEmailOutboxHandler handler(org.springframework.core.io.ResourceLoader resources, String displayName) {
        return handler(resources, displayName, WEB);
    }

    private InboxEmailOutboxHandler handler(org.springframework.core.io.ResourceLoader resources, String displayName, String webUrl) {
        return handler(resources, displayName, webUrl, "");
    }

    private InboxEmailOutboxHandler handler(org.springframework.core.io.ResourceLoader resources, String displayName,
                                            String webUrl, String pixelUrl) {
        return new InboxEmailOutboxHandler(resolver, userService, mailUtil, objectMapper, resources, FROM, displayName,
                webUrl, pixelUrl);
    }

    private OutboxMessage message(InboxNotificationKind kind, long sourceId) throws Exception {
        return message(1L, kind, sourceId);
    }

    private OutboxMessage message(long orgId, InboxNotificationKind kind, long sourceId) throws Exception {
        return OutboxMessage.builder().type(OutboxMessageType.INBOX_EMAIL)
                .payload(objectMapper.writeValueAsString(new InboxEmailPayload(9L, orgId, 4L, kind, sourceId))).build();
    }

    private static UserEmailNotificationRecipientResultBO recipient() {
        return new UserEmailNotificationRecipientResultBO("user@example.com", true);
    }

    private static NotificationResolvedSourceBO source(String projectTitle, String itemTitle, NotificationTaskSlotBO slot) {
        NotificationSourceResultBO source = new NotificationSourceResultBO(1L, projectTitle, 7L, itemTitle, slot);
        InboxNotificationKind kind = slot == null ? InboxNotificationKind.ITEM_COMPLETED : InboxNotificationKind.TASK_READY;
        String target = slot == null ? "/dashboard/planning/1/items/7" : "/dashboard/planning/1/items/7?taskInstanceId=202";
        return new NotificationResolvedSourceBO(source, List.of(), kind.getDesc(),
                InboxEmailCopy.message(kind, source), target, null);
    }

    private static NotificationResolvedSourceBO resolved(InboxNotificationKind kind,
                                                         NotificationSourceResultBO source, long sourceId) {
        String target = switch (kind) {
            case TASK_READY, TASK_ASSIGNED, TASK_COMPLETED -> "/dashboard/planning/" + source.getProjectId()
                    + "/items/" + source.getItemId() + "?taskInstanceId=" + sourceId;
            case TASK_REJECTED -> "/dashboard/planning/" + source.getProjectId()
                    + "/items/" + source.getItemId() + "?taskInstanceId=" + source.getTaskInstanceId();
            case ITEM_COMPLETED -> "/dashboard/planning/" + source.getProjectId() + "/items/" + source.getItemId();
            case JOIN_APPLICATION -> "/dashboard/org-admin/applications";
            case DELETION_REQUEST -> "/dashboard/org-admin/deletion-requests";
            case PROJECT_LEADER_TRANSFERRED, PROJECT_MAINTAINER_GRANTED, PROJECT_MAINTAINER_REVOKED ->
                    "/dashboard/planning/" + source.getProjectId();
        };
        return new NotificationResolvedSourceBO(source, List.of(), kind.getDesc(),
                InboxEmailCopy.message(kind, source), target, null);
    }

    private static String link(InboxNotificationKind kind, long sourceId) {
        String target = kind == InboxNotificationKind.ITEM_COMPLETED
                ? "/dashboard/planning/1/items/7"
                : "/dashboard/planning/1/items/7?taskInstanceId=" + sourceId;
        return InboxEmailLink.href("https://oa.example", 1L, target, 9L);
    }
    private MailMessage sent() {
        ArgumentCaptor<MailMessage> captor = ArgumentCaptor.forClass(MailMessage.class);
        verify(mailUtil, org.mockito.Mockito.atLeastOnce()).send(captor.capture());
        return captor.getValue();
    }
}
