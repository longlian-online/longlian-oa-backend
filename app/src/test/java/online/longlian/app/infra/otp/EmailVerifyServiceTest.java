package online.longlian.app.infra.otp;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.mapper.EmailVerifyOtpMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.common.OTPGenerateContextBO;
import online.longlian.app.pojo.bo.common.OneTimePasswordCreateParamsBO;
import online.longlian.app.pojo.entity.EmailVerifyOtp;
import online.longlian.app.pojo.entity.OneTimePassword;
import online.longlian.common.enumeration.EmailVerifyBusinessType;
import online.longlian.common.enumeration.OTPStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailVerifyServiceTest {

    @Mock
    private OneTimePasswordService oneTimePasswordService;
    @Mock
    private EmailVerifyOtpMapper emailVerifyOtpMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private EmailVerifyCodeAsyncSender emailVerifyCodeAsyncSender;

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clear();
    }

    @Test
    void shouldSendEmailOnlyAfterTransactionCommit() {
        when(userMapper.selectCount(any())).thenReturn(1L);
        when(emailVerifyOtpMapper.selectCount(any())).thenReturn(0L);
        when(oneTimePasswordService.generateUniqueCode(anyInt(), any())).thenReturn("ABC123");
        when(oneTimePasswordService.generateOTP(any()))
                .thenReturn(OneTimePassword.builder().id(1L).build());
        assignEmailVerifyOtpId();

        TransactionSynchronizationManager.initSynchronization();
        service().generate(params());

        verify(emailVerifyCodeAsyncSender, never()).send(any(), anyString(), anyString());
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
        verify(emailVerifyCodeAsyncSender).send(eq(2L), eq("user@example.com"), anyString());
    }

    @Test
    void shouldRejectGenerateWithoutTransactionSynchronization() {
        when(userMapper.selectCount(any())).thenReturn(1L);
        when(emailVerifyOtpMapper.selectCount(any())).thenReturn(0L);
        when(oneTimePasswordService.generateOTP(any()))
                .thenReturn(OneTimePassword.builder().id(1L).build());

        assertThatThrownBy(() -> service().generate(params()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Transaction synchronization is not active");
        verify(emailVerifyCodeAsyncSender, never()).send(any(), anyString(), anyString());
    }

    @Test
    void shouldRejectRegisterCodeForExistingEmailBeforeCreatingOtp() {
        when(userMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> service().generate(params(EmailVerifyBusinessType.REGISTER)))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("邮箱已存在");

        verify(emailVerifyOtpMapper, never()).selectCount(any());
        verify(oneTimePasswordService, never()).generateOTP(any());
        verify(emailVerifyOtpMapper, never()).insert(any(EmailVerifyOtp.class));
        verify(emailVerifyCodeAsyncSender, never()).send(any(), anyString(), anyString());
    }

    @Test
    void shouldAllowRegisterCodeForUnusedEmail() {
        when(userMapper.selectCount(any())).thenReturn(0L);
        when(emailVerifyOtpMapper.selectCount(any())).thenReturn(0L);
        when(oneTimePasswordService.generateOTP(any()))
                .thenReturn(OneTimePassword.builder().id(1L).build());
        assignEmailVerifyOtpId();

        TransactionSynchronizationManager.initSynchronization();
        service().generate(params(EmailVerifyBusinessType.REGISTER));

        verify(oneTimePasswordService).generateOTP(any());
        verify(emailVerifyOtpMapper).insert(any(EmailVerifyOtp.class));
    }

    @ParameterizedTest
    @EnumSource(value = EmailVerifyBusinessType.class, names = {"LOGIN", "FORGOT_PASSWORD"})
    void shouldAllowCodeForRegisteredEmail(EmailVerifyBusinessType businessType) {
        when(userMapper.selectCount(any())).thenReturn(1L);
        when(emailVerifyOtpMapper.selectCount(any())).thenReturn(0L);
        when(oneTimePasswordService.generateOTP(any()))
                .thenReturn(OneTimePassword.builder().id(1L).build());
        assignEmailVerifyOtpId();

        TransactionSynchronizationManager.initSynchronization();
        service().generate(params(businessType));

        verify(oneTimePasswordService).generateOTP(any());
    }

    @ParameterizedTest
    @EnumSource(value = EmailVerifyBusinessType.class, names = {"LOGIN", "FORGOT_PASSWORD"})
    void shouldRejectCodeForUnregisteredEmailBeforeCreatingOtp(EmailVerifyBusinessType businessType) {
        when(userMapper.selectCount(any())).thenReturn(0L);

        assertThatThrownBy(() -> service().generate(params(businessType)))
                .isInstanceOf(AppException.class)
                .hasMessage("该邮箱尚未注册，请先注册");

        verify(emailVerifyOtpMapper, never()).selectCount(any());
        verify(oneTimePasswordService, never()).generateOTP(any());
        verify(emailVerifyOtpMapper, never()).insert(any(EmailVerifyOtp.class));
        verify(emailVerifyCodeAsyncSender, never()).send(any(), anyString(), anyString());
    }

    @Test
    void shouldRejectBindEmailCodeForExistingEmailBeforeCreatingOtp() {
        when(userMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> service().generate(params(EmailVerifyBusinessType.BIND_EMAIL)))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("邮箱已存在");

        verify(oneTimePasswordService, never()).generateOTP(any());
        verify(emailVerifyOtpMapper, never()).insert(any(EmailVerifyOtp.class));
    }

    @Test
    void shouldAllowBindEmailCodeForUnusedEmail() {
        when(userMapper.selectCount(any())).thenReturn(0L);
        when(emailVerifyOtpMapper.selectCount(any())).thenReturn(0L);
        when(oneTimePasswordService.generateOTP(any()))
                .thenReturn(OneTimePassword.builder().id(1L).build());
        assignEmailVerifyOtpId();

        TransactionSynchronizationManager.initSynchronization();
        service().generate(params(EmailVerifyBusinessType.BIND_EMAIL));

        verify(oneTimePasswordService).generateOTP(any());
        verify(emailVerifyOtpMapper).insert(any(EmailVerifyOtp.class));
    }

    @Test
    void shouldExpirePreviousCodesForSameReceiverAndBusinessWhenResending() {
        when(userMapper.selectCount(any())).thenReturn(1L);
        when(emailVerifyOtpMapper.selectCount(any())).thenReturn(0L);
        when(oneTimePasswordService.generateUniqueCode(anyInt(), any())).thenReturn("ABC123");
        when(oneTimePasswordService.generateOTP(any()))
                .thenReturn(OneTimePassword.builder().id(1L).build());
        assignEmailVerifyOtpId();

        TransactionSynchronizationManager.initSynchronization();
        service().generate(params());

        verify(emailVerifyOtpMapper).expirePreviousCodes(
                eq("user@example.com"), eq(EmailVerifyBusinessType.LOGIN), any(), any(), eq(OTPStatus.PENDING));
        verify(oneTimePasswordService, never()).revokeOTP(any());
    }

    @Test
    void shouldPersistUniqueCodeGeneratedByOtpService() {
        when(userMapper.selectCount(any())).thenReturn(1L);
        when(emailVerifyOtpMapper.selectCount(any())).thenReturn(0L);
        when(oneTimePasswordService.generateUniqueCode(anyInt(), any())).thenReturn("UNIQ01");
        when(oneTimePasswordService.generateOTP(any()))
                .thenReturn(OneTimePassword.builder().id(1L).build());
        assignEmailVerifyOtpId();

        TransactionSynchronizationManager.initSynchronization();
        service().generate(params());

        ArgumentCaptor<OneTimePasswordCreateParamsBO> captor =
                ArgumentCaptor.forClass(OneTimePasswordCreateParamsBO.class);
        verify(oneTimePasswordService).generateOTP(captor.capture());
        assertThat(captor.getValue().getCode()).isEqualTo("UNIQ01");
    }

    private EmailVerifyService service() {
        return new EmailVerifyService(
                oneTimePasswordService,
                emailVerifyOtpMapper,
                userMapper,
                emailVerifyCodeAsyncSender,
                Clock.systemUTC()
        );
    }

    private void assignEmailVerifyOtpId() {
        doAnswer(invocation -> {
            invocation.<EmailVerifyOtp>getArgument(0).setId(2L);
            return 1;
        }).when(emailVerifyOtpMapper).insert(any(EmailVerifyOtp.class));
    }

    @Test
    void shouldRejectBlankEmailAndFrequentSend() {
        EmailVerifyService localService = new EmailVerifyService(
                oneTimePasswordService, emailVerifyOtpMapper, userMapper,
                org.mockito.Mockito.mock(EmailVerifyCodeAsyncSender.class),
                Clock.fixed(java.time.Instant.parse("2026-11-29T10:00:00Z"), java.time.ZoneOffset.UTC));
        assertThatThrownBy(() -> localService.generate(OTPGenerateContextBO.builder()
                .receiver("   ").businessType(EmailVerifyBusinessType.REGISTER).build()))
                .isInstanceOf(online.longlian.app.common.exception.AppException.class)
                .extracting("code").isEqualTo(online.longlian.app.common.result.ResultCode.OPERATION_FAIL.getCode());

        when(userMapper.selectCount(any())).thenReturn(0L);
        when(emailVerifyOtpMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> localService.generate(OTPGenerateContextBO.builder()
                .receiver("test@example.com").businessType(EmailVerifyBusinessType.REGISTER).build()))
                .isInstanceOf(online.longlian.app.common.exception.AppException.class)
                .hasMessageContaining("发送验证码过于频繁");
    }

    private OTPGenerateContextBO params() {
        return params(EmailVerifyBusinessType.LOGIN);
    }

    private OTPGenerateContextBO params(EmailVerifyBusinessType businessType) {
        return OTPGenerateContextBO.builder()
                .receiver("user@example.com")
                .businessType(businessType)
                .creatorId(1L)
                .build();
    }
}
