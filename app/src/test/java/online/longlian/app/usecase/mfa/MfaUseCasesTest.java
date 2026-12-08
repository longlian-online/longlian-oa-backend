package online.longlian.app.usecase.mfa;

import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.common.enumeration.MfaVerifyMethod;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.otp.OTPServiceFactory;
import online.longlian.app.infra.otp.OTPStrategyService;
import online.longlian.app.mapper.AdminMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.auth.MfaTotpInitResultBO;
import online.longlian.app.pojo.bo.auth.SessionLoginResultBO;
import online.longlian.app.pojo.entity.Admin;
import online.longlian.app.pojo.entity.OneTimePassword;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.service.auth.admin.AdminSessionService;
import online.longlian.app.service.auth.mfa.MfaService;
import online.longlian.app.service.auth.session.SessionService;
import online.longlian.common.enumeration.OTPType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MfaUseCasesTest {

    @Mock private UserMapper userMapper;
    @Mock private AdminMapper adminMapper;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private OTPServiceFactory otpServiceFactory;
    @Mock private OTPStrategyService otpStrategyService;
    @Mock private MfaService mfaService;
    @Mock private SessionService sessionService;
    @Mock private AdminSessionService adminSessionService;

    @Test
    void shouldVerifyPasswordOrEmailCodeOnUserInitAndReissueOnDisable() {
        UserMfaUseCase useCase = new UserMfaUseCase(
                userMapper, passwordEncoder, otpServiceFactory, mfaService, sessionService);
        User user = User.builder().id(10L).username("alice").password("hash").email("a@example.com").build();
        when(userMapper.selectById(10L)).thenReturn(user);
        when(passwordEncoder.matches("wrong", "hash")).thenReturn(false);

        assertThatThrownBy(() -> useCase.initTotpSetup(10L, "PASSWORD", "wrong", null))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        assertThatThrownBy(() -> useCase.initTotpSetup(10L, "EMAIL_CODE", null, "   "))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());
        assertThatThrownBy(() -> useCase.disableMfa(10L, "wrong", MfaVerifyMethod.TOTP, "123456"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(otpStrategyService);
        when(otpStrategyService.getValid(any())).thenReturn(OneTimePassword.builder().id(99L).build());
        when(mfaService.initTotpSetup(MfaSubjectType.USER, 10L, "alice"))
                .thenReturn(MfaTotpInitResultBO.builder().setupToken("s1").build());

        MfaTotpInitResultBO init = useCase.initTotpSetup(10L, "EMAIL_CODE", null, "ABC123");
        assertThat(init.getSetupToken()).isEqualTo("s1");
        verify(otpStrategyService).use(any());

        when(passwordEncoder.matches("ok", "hash")).thenReturn(true);
        when(sessionService.reissueSessionAfterRevocation(eq(10L), any()))
                .thenReturn(SessionLoginResultBO.builder().token("new-tok").refreshToken("new-ref").build());

        SessionLoginResultBO reissued = useCase.disableMfa(10L, "ok", MfaVerifyMethod.TOTP, "123456");
        assertThat(reissued.getToken()).isEqualTo("new-tok");
        assertThat(reissued.getRefreshToken()).isEqualTo("new-ref");
        verify(mfaService).disableMfa(MfaSubjectType.USER, 10L, MfaVerifyMethod.TOTP, "123456");
    }

    @Test
    void shouldVerifyPasswordOnAdminInitAndReissueTokenOnDisable() {
        AdminMfaUseCase useCase = new AdminMfaUseCase(adminMapper, passwordEncoder, mfaService, adminSessionService);
        Admin admin = Admin.builder().id(1L).username("root").password("hash").role("root").build();
        when(adminMapper.selectById(1L)).thenReturn(admin);
        when(passwordEncoder.matches("ok", "hash")).thenReturn(true);
        when(mfaService.initTotpSetup(MfaSubjectType.ADMIN, 1L, "root"))
                .thenReturn(MfaTotpInitResultBO.builder().setupToken("s2").build());

        assertThat(useCase.initTotpSetup(1L, "ok").getSetupToken()).isEqualTo("s2");

        when(adminSessionService.reissueTokenAfterRevocation(eq(1L), any())).thenReturn("new-admin-tok");
        assertThat(useCase.disableMfa(1L, "ok", MfaVerifyMethod.TOTP, "654321")).isEqualTo("new-admin-tok");
        verify(mfaService).disableMfa(MfaSubjectType.ADMIN, 1L, MfaVerifyMethod.TOTP, "654321");

        useCase.getStatus(1L);
        useCase.confirmTotpSetup(1L, "s2", "123456");
        useCase.regenerateRecoveryCodes(1L, "123456");
        verify(mfaService).getStatus(MfaSubjectType.ADMIN, 1L);
        verify(mfaService).confirmTotpSetup(MfaSubjectType.ADMIN, 1L, "s2", "123456");
        verify(mfaService).regenerateRecoveryCodes(MfaSubjectType.ADMIN, 1L, "123456");

        when(passwordEncoder.matches("bad", "hash")).thenReturn(false);
        assertThatThrownBy(() -> useCase.initTotpSetup(1L, "bad")).isInstanceOf(AppException.class);
        assertThatThrownBy(() -> useCase.disableMfa(1L, "bad", MfaVerifyMethod.TOTP, "123456")).isInstanceOf(AppException.class);
        when(adminMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> useCase.initTotpSetup(99L, "ok")).isInstanceOf(AppException.class);
    }

    @Test
    void shouldCoverUserMfaUseCaseRemainingPaths() {
        UserMfaUseCase useCase = new UserMfaUseCase(
                userMapper, passwordEncoder, otpServiceFactory, mfaService, sessionService);
        User noEmailUser = User.builder().id(11L).username("bob").password("hash").email("").build();
        when(userMapper.selectById(11L)).thenReturn(noEmailUser);
        assertThatThrownBy(() -> useCase.initTotpSetup(11L, "EMAIL_CODE", null, "ABC123"))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> useCase.initTotpSetup(11L, "UNKNOWN", null, null))
                .isInstanceOf(AppException.class);

        useCase.getStatus(11L);
        useCase.confirmTotpSetup(11L, "s1", "123456");
        useCase.regenerateRecoveryCodes(11L, "123456");
        verify(mfaService).getStatus(MfaSubjectType.USER, 11L);
        verify(mfaService).confirmTotpSetup(MfaSubjectType.USER, 11L, "s1", "123456");
        verify(mfaService).regenerateRecoveryCodes(MfaSubjectType.USER, 11L, "123456");

        when(userMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> useCase.confirmTotpSetup(99L, "s1", "123456"))
                .isInstanceOf(AppException.class);
    }
}
