package online.longlian.app.usecase.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.infra.mail.MailMessage;
import online.longlian.app.infra.mail.SmtpMailClient;
import online.longlian.app.infra.outbox.OutboxPermanentException;
import online.longlian.app.infra.outbox.OutboxSkipException;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.pojo.entity.User;
import online.longlian.common.enumeration.OutboxMessageType;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GroupApplicationApprovedEmailOutboxHandlerTest {

    private static final LocalDateTime EXECUTE_TIME = LocalDateTime.of(2026, 12, 2, 22, 50);
    private static final String DISPLAY_NAME = "龙联<OA>";
    private static final String FROM = "mailer@example.com";
    private static final String WEB = "https://oa.example/";

    @Mock private OrganizationMapper organizationMapper;
    @Mock private UserMapper userMapper;
    @Mock private SmtpMailClient mailUtil;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private GroupApplicationApprovedEmailOutboxHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GroupApplicationApprovedEmailOutboxHandler(
                organizationMapper, userMapper, mailUtil, objectMapper,
                new DefaultResourceLoader(), FROM, DISPLAY_NAME, WEB, "");
    }

    @Test
    void shouldAlwaysSendApprovedEmailEvenWhenUserDisabledEmailNotifications() throws Exception {
        when(organizationMapper.selectById(10L)).thenReturn(Organization.builder()
                .id(10L).name("测试<汉化组>").status(Status.ENABLED).build());
        when(userMapper.selectById(5L)).thenReturn(User.builder()
                .id(5L)
                .email("  member@example.com  ")
                .status(Status.ENABLED)
                .config("{\"emailNotificationsEnabled\":false}")
                .build());

        handler.deliver(message(88L, 10L, 5L), EXECUTE_TIME);

        ArgumentCaptor<MailMessage> captor = ArgumentCaptor.forClass(MailMessage.class);
        verify(mailUtil).send(captor.capture());
        MailMessage sent = captor.getValue();
        assertThat(sent.from()).isEqualTo(FROM);
        assertThat(sent.to()).containsExactly("member@example.com");
        assertThat(sent.fromPersonalName()).isEqualTo(DISPLAY_NAME);
        assertThat(sent.subject()).isEqualTo("入组申请已通过");
        assertThat(sent.htmlBody()).contains("<title>入组申请已通过</title>");
        assertThat(sent.htmlBody()).contains(HtmlUtils.htmlEscape("你加入「测试<汉化组>」的入组申请已通过，现在可以前往工作台开始协作。"));
        assertThat(sent.htmlBody()).doesNotContain("测试<汉化组>");
        assertThat(sent.htmlBody()).contains("href=\"https://oa.example/dashboard\"");
        assertThat(sent.htmlBody()).contains(">系统通知</p>");
        assertThat(sent.htmlBody()).doesNotContain(">协作通知</p>");
        assertThat(sent.htmlBody()).contains("本邮件由 " + HtmlUtils.htmlEscape(DISPLAY_NAME) + " 自动发送，请勿回复。");
    }

    @Test
    void shouldSkipWhenOrganizationMissingOrDisabled() throws Exception {
        when(organizationMapper.selectById(10L)).thenReturn(null);
        assertThatThrownBy(() -> handler.deliver(message(88L, 10L, 5L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class);

        when(organizationMapper.selectById(10L)).thenReturn(Organization.builder()
                .id(10L).name("测试组").status(Status.DISABLED).build());
        assertThatThrownBy(() -> handler.deliver(message(88L, 10L, 5L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class);

        verifyNoInteractions(mailUtil);
    }

    @Test
    void shouldSkipWhenUserMissingDisabledOrWithoutEmail() throws Exception {
        when(organizationMapper.selectById(10L)).thenReturn(Organization.builder()
                .id(10L).name("测试组").status(Status.ENABLED).build());

        when(userMapper.selectById(5L)).thenReturn(null);
        assertThatThrownBy(() -> handler.deliver(message(88L, 10L, 5L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class);

        when(userMapper.selectById(5L)).thenReturn(User.builder()
                .id(5L).email("a@example.com").status(Status.DISABLED).build());
        assertThatThrownBy(() -> handler.deliver(message(88L, 10L, 5L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class);

        when(userMapper.selectById(5L)).thenReturn(User.builder()
                .id(5L).email("   ").status(Status.ENABLED).build());
        assertThatThrownBy(() -> handler.deliver(message(88L, 10L, 5L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class);

        verifyNoInteractions(mailUtil);

        when(userMapper.selectById(5L)).thenReturn(User.builder()
                .id(5L).email("bad@example.com").status(Status.ENABLED).build());
        org.mockito.Mockito.doThrow(new online.longlian.app.infra.mail.InvalidMailRecipientException("invalidCount=1"))
                .when(mailUtil).send(org.mockito.ArgumentMatchers.any());
        assertThatThrownBy(() -> handler.deliver(message(88L, 10L, 5L), EXECUTE_TIME))
                .isInstanceOf(OutboxSkipException.class)
                .hasMessage("收件人邮箱地址无效");
    }

    @Test
    void shouldFailPermanentlyWhenPayloadInvalid() {
        OutboxMessage invalidJson = OutboxMessage.builder()
                .type(OutboxMessageType.GROUP_APPLICATION_APPROVED_EMAIL)
                .payload("{broken")
                .build();
        assertThatThrownBy(() -> handler.deliver(invalidJson, EXECUTE_TIME))
                .isInstanceOf(OutboxPermanentException.class);

        OutboxMessage missingFields = OutboxMessage.builder()
                .type(OutboxMessageType.GROUP_APPLICATION_APPROVED_EMAIL)
                .payload("{\"applicationId\":88}")
                .build();
        assertThatThrownBy(() -> handler.deliver(missingFields, EXECUTE_TIME))
                .isInstanceOf(OutboxPermanentException.class);

        verifyNoInteractions(mailUtil);
    }

    private OutboxMessage message(Long applicationId, Long orgId, Long userId) throws Exception {
        return OutboxMessage.builder()
                .id(1L)
                .type(OutboxMessageType.GROUP_APPLICATION_APPROVED_EMAIL)
                .dedupeKey(Long.toString(applicationId))
                .payload(objectMapper.writeValueAsString(new GroupApplicationApprovedPayload(applicationId, orgId, userId)))
                .build();
    }
}
