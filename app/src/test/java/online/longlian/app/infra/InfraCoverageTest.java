package online.longlian.app.infra;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.MailUtil;
import online.longlian.app.infra.audit.UserOperationLogService;
import online.longlian.app.infra.mail.EmailNotificationService;
import online.longlian.app.infra.otp.EmailVerifyCodeAsyncSender;
import online.longlian.app.infra.otp.EmailVerifyService;
import online.longlian.app.infra.otp.OTPServiceFactory;
import online.longlian.app.infra.otp.OneTimePasswordService;
import online.longlian.app.infra.otp.OrganizationJoinInviteService;
import online.longlian.app.infra.outbox.OutboxService;
import online.longlian.app.mapper.EmailVerifyOtpMapper;
import online.longlian.app.mapper.OrganizationJoinOtpMapper;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.OutboxMessageMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.mapper.UserOperationLogMapper;
import online.longlian.app.pojo.bo.common.OTPGenerateContextBO;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.common.enumeration.EmailVerifyBusinessType;
import online.longlian.common.enumeration.OTPType;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.UserOperationType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InfraCoverageTest {

    @Mock
    private UserOperationLogMapper userOperationLogMapper;
    @Mock
    private MailUtil mailUtil;
    @Mock
    private ResourceLoader resourceLoader;
    @Mock
    private OneTimePasswordService oneTimePasswordService;
    @Mock
    private EmailVerifyOtpMapper emailVerifyOtpMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private EmailVerifyCodeAsyncSender emailVerifyCodeAsyncSender;
    @Mock
    private OrganizationJoinOtpMapper organizationJoinOtpMapper;
    @Mock
    private OrganizationMapper organizationMapper;
    @Mock
    private OutboxMessageMapper outboxMessageMapper;

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-11-29T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void userOperationLogServiceSwallowsInsertFailure() {
        UserOperationLogService service = new UserOperationLogService(userOperationLogMapper, fixedClock);
        when(userOperationLogMapper.insert(any(online.longlian.app.pojo.entity.UserOperationLog.class)))
                .thenThrow(new RuntimeException("db down"));

        assertThatCode(() -> service.log(1L, 2L, 3L, UserOperationType.TASK_CLAIM, null))
                .doesNotThrowAnyException();
    }

    @Test
    void emailNotificationServiceThrowsWhenTemplateMissing() {
        Resource missing = mock(Resource.class);
        when(missing.exists()).thenReturn(false);
        when(resourceLoader.getResource("classpath:missing.html")).thenReturn(missing);

        assertThatThrownBy(() -> new EmailNotificationService(
                mailUtil, resourceLoader, "no-reply@example.com", "LongLian", "classpath:missing.html"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("加载邮件HTML模板失败");
    }

    @Test
    void emailVerifyServiceRejectsBlankEmailAndFrequentSend() {
        EmailVerifyService service = new EmailVerifyService(
                oneTimePasswordService, emailVerifyOtpMapper, userMapper, emailVerifyCodeAsyncSender, fixedClock);

        assertThatThrownBy(() -> service.generate(OTPGenerateContextBO.builder()
                .receiver("   ").businessType(EmailVerifyBusinessType.REGISTER).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        when(userMapper.selectCount(any())).thenReturn(0L);
        when(emailVerifyOtpMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> service.generate(OTPGenerateContextBO.builder()
                .receiver("test@example.com").businessType(EmailVerifyBusinessType.REGISTER).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("发送验证码过于频繁");
    }

    @Test
    void otpServiceFactoryThrowsForUnsupportedType() {
        OTPServiceFactory factory = new OTPServiceFactory(List.of());
        assertThatThrownBy(() -> factory.get(OTPType.EmailVerify))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());
    }

    @Test
    void organizationJoinInviteServiceRejectsMissingOrDisabledOrg() {
        OrganizationJoinInviteService service = new OrganizationJoinInviteService(
                oneTimePasswordService, organizationJoinOtpMapper, organizationMapper);

        when(organizationMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> service.generate(OTPGenerateContextBO.builder().orgId(99L).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());

        when(organizationMapper.selectById(100L))
                .thenReturn(Organization.builder().id(100L).status(Status.DISABLED).build());
        assertThatThrownBy(() -> service.generate(OTPGenerateContextBO.builder().orgId(100L).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());
    }

    @Test
    void outboxServiceSkipsEmptyOrNullBatch() {
        OutboxService service = new OutboxService(outboxMessageMapper);
        service.enqueueAll(null);
        service.enqueueAll(List.of());
        verifyNoInteractions(outboxMessageMapper);
    }
}
