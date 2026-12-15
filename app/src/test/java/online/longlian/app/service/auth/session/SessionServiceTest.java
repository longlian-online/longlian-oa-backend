package online.longlian.app.service.auth.session;

import io.jsonwebtoken.Claims;
import online.longlian.app.common.constants.RedisConstants;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.UserDetailImpl;
import online.longlian.app.common.security.UserDetailsServiceImpl;
import online.longlian.app.common.util.JwtUtil;
import online.longlian.app.infra.otp.OTPServiceFactory;
import online.longlian.app.infra.otp.OTPStrategyService;
import online.longlian.app.pojo.bo.auth.SessionLoginByCodeParamsBO;
import online.longlian.app.pojo.bo.auth.SessionLoginByPwdParamsBO;
import online.longlian.app.pojo.bo.auth.SessionLoginResultBO;
import online.longlian.app.pojo.bo.auth.SessionLogoutParamsBO;
import online.longlian.app.pojo.bo.auth.SessionRefreshResultBO;
import online.longlian.app.pojo.bo.common.DefaultOrganizationResultBO;
import online.longlian.app.pojo.bo.common.LoginSessionCacheBO;
import online.longlian.app.pojo.bo.common.OTPUseContextBO;
import online.longlian.app.pojo.bo.common.OTPValidateContextBO;
import online.longlian.app.pojo.entity.OneTimePassword;
import online.longlian.app.service.auth.RefreshSessionStore;
import online.longlian.app.service.auth.RefreshSessionStore.AccountUnavailableException;
import online.longlian.app.service.auth.RefreshSessionStore.CreatedRefresh;
import online.longlian.app.service.auth.RefreshSessionStore.RefreshStatus;
import online.longlian.app.service.auth.TokenBlacklistService;
import online.longlian.app.service.auth.mfa.MfaService;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.common.enumeration.EmailVerifyBusinessType;
import online.longlian.common.enumeration.OTPType;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TokenType;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SessionServiceTest {

    @Mock private TokenBlacklistService tokenBlacklistService;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private OTPServiceFactory otpServiceFactory;
    @Mock private OTPStrategyService otpStrategyService;
    @Mock private RedisTemplate<String, Object> redisTemplate;
    @Mock private ValueOperations<String, Object> valueOperations;
    @Mock private JwtUtil jwtUtil;
    @Mock private OrganizationMembershipService organizationMembershipService;
    @Mock private RefreshSessionStore refreshSessionStore;
    @Mock private UserDetailsServiceImpl userDetailsService;
    @Mock private MfaService mfaService;
    @Mock private Clock clock;
    @Mock private Claims claims;

    private SessionService service;

    @BeforeEach
    void setUp() {
        service = new SessionService(tokenBlacklistService, passwordEncoder, otpServiceFactory, redisTemplate,
                jwtUtil, organizationMembershipService, refreshSessionStore, userDetailsService, mfaService, clock);
    }

    @Test
    void shouldLoginByPwdAndCacheSessionWithoutRoles() {
        when(userDetailsService.loadUserByUsernameOnly("user")).thenReturn(enabledUser());
        when(passwordEncoder.matches("123456", "encoded-pwd")).thenReturn(true);
        stubSessionIssuance("ORG_ADMIN", true);

        SessionLoginResultBO result = service.loginByPwd(pwdParams("user", "123456"));

        assertThat(result.getUserId()).isEqualTo(7L);
        assertThat(result.getDefaultOrgId()).isEqualTo(11L);
        assertThat(result.getRole()).isEqualTo("ORG_ADMIN");
        assertThat(result.getToken()).isEqualTo("token");
        assertThat(result.getRefreshToken()).isNotBlank();
        ArgumentCaptor<LoginSessionCacheBO> cached = ArgumentCaptor.forClass(LoginSessionCacheBO.class);
        verify(valueOperations).set(eq(RedisConstants.LOGIN_USER + 7L), cached.capture(), eq(15L), eq(TimeUnit.SECONDS));
        assertThat(cached.getValue().getUserId()).isEqualTo(7L);
        assertThat(cached.getValue().getUsername()).isEqualTo("user");
        assertThat(LoginSessionCacheBO.class.getDeclaredFields())
                .extracting(Field::getName)
                .doesNotContain("role", "roles", "permissions", "currentOrgId");
        verify(organizationMembershipService).findDefault(7L);
    }

    @Test
    void shouldOmitBlankDefaultRoleWhenLoginByPwd() {
        when(userDetailsService.loadUserByUsernameOnly("user")).thenReturn(enabledUser());
        when(passwordEncoder.matches("123456", "encoded-pwd")).thenReturn(true);
        stubSessionIssuance(" ", false);

        SessionLoginResultBO result = service.loginByPwd(pwdParams("user", "123456"));

        assertThat(result.getRole()).isNull();
        assertThat(result.getDefaultOrgId()).isEqualTo(11L);
        assertThat(result.getRefreshToken()).isEqualTo("refresh");
    }

    @Test
    void shouldSucceedLoginByPwdWhenProfileCacheWriteFails() {
        when(userDetailsService.loadUserByUsernameOnly("user")).thenReturn(enabledUser());
        when(passwordEncoder.matches("123456", "encoded-pwd")).thenReturn(true);
        stubSessionIssuance("ORG_USER", false);
        doThrow(new IllegalStateException("redis")).when(valueOperations)
                .set(any(), any(), eq(15L), eq(TimeUnit.SECONDS));

        SessionLoginResultBO result = service.loginByPwd(pwdParams("user", "123456"));

        assertThat(result.getToken()).isEqualTo("token");
    }

    @Test
    void shouldRejectLoginByPwdWhenUserNotFound() {
        when(userDetailsService.loadUserByUsernameOnly("missing"))
                .thenThrow(new AppException(ResultCode.USER_NOT_EXIT));

        assertAppException(() -> service.loginByPwd(pwdParams("missing", "123456")),
                ResultCode.USER_NOT_EXIT, ResultCode.USER_NOT_EXIT.getMsg());

        verifyNoInteractions(passwordEncoder, refreshSessionStore, jwtUtil, redisTemplate);
    }

    @Test
    void shouldRejectLoginByPwdWhenUserHasPendingGroupApplication() {
        when(userDetailsService.loadUserByUsernameOnly("pending"))
                .thenThrow(new AppException(ResultCode.OPERATION_FAIL, "入组申请审批中，请耐心等待"));

        assertAppException(() -> service.loginByPwd(pwdParams("pending", "123456")),
                ResultCode.OPERATION_FAIL, "操作失败，入组申请审批中，请耐心等待");

        verifyNoInteractions(passwordEncoder, refreshSessionStore);
    }

    @Test
    void shouldRejectLoginByPwdWhenAccountDisabled() {
        when(userDetailsService.loadUserByUsernameOnly("disabled")).thenReturn(disabledUser());

        assertAppException(() -> service.loginByPwd(pwdParams("disabled", "123456")),
                ResultCode.OPERATION_FAIL, "操作失败，账号已被禁用");

        verifyNoInteractions(passwordEncoder, refreshSessionStore, redisTemplate);
    }

    @Test
    void shouldRejectLoginByPwdWhenPasswordMismatch() {
        when(userDetailsService.loadUserByUsernameOnly("user")).thenReturn(enabledUser());
        when(passwordEncoder.matches("wrong", "encoded-pwd")).thenReturn(false);

        assertAppException(() -> service.loginByPwd(pwdParams("user", "wrong")),
                ResultCode.OPERATION_FAIL, "操作失败，账号或密码错误");

        verifyNoInteractions(refreshSessionStore, jwtUtil, redisTemplate);
    }

    @Test
    void shouldLoginByCodeAndConsumeOtpAfterValidatingUser() {
        OneTimePassword otp = OneTimePassword.builder().id(99L).build();
        OTPValidateContextBO expectedValidate = OTPValidateContextBO.builder()
                .code("123456")
                .target("user@example.com")
                .businessType(EmailVerifyBusinessType.LOGIN)
                .build();
        OTPUseContextBO expectedUse = OTPUseContextBO.builder().otpId(99L).build();

        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(otpStrategyService);
        when(otpStrategyService.getValid(expectedValidate)).thenReturn(otp);
        when(userDetailsService.loadUserByEmailOnly("user@example.com")).thenReturn(enabledUser());
        stubSessionIssuance("ORG_USER", false);

        SessionLoginResultBO result = service.loginByCode(codeParams("user@example.com", "123456"));

        assertThat(result.getUserId()).isEqualTo(7L);
        assertThat(result.getToken()).isEqualTo("token");
        assertThat(result.getRefreshToken()).isEqualTo("refresh");
        assertThat(result.getRole()).isEqualTo("ORG_USER");
        assertThat(result.getDefaultOrgId()).isEqualTo(11L);

        InOrder order = inOrder(otpStrategyService, userDetailsService, refreshSessionStore);
        order.verify(otpStrategyService).getValid(expectedValidate);
        order.verify(userDetailsService).loadUserByEmailOnly("user@example.com");
        order.verify(otpStrategyService).use(expectedUse);
        order.verify(refreshSessionStore).create(eq(7L), eq(10L), eq(Duration.ofSeconds(120)), any());
    }

    @Test
    void shouldRejectLoginByCodeWhenOtpInvalid() {
        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(otpStrategyService);
        when(otpStrategyService.getValid(any()))
                .thenThrow(new AppException(ResultCode.OPERATION_FAIL, "验证码不存在"));

        assertAppException(() -> service.loginByCode(codeParams("user@example.com", "000000")),
                ResultCode.OPERATION_FAIL, "操作失败，验证码不存在");

        verify(otpStrategyService, never()).use(any());
        verifyNoInteractions(userDetailsService, refreshSessionStore);
    }

    @Test
    void shouldRejectLoginByCodeWithoutConsumingOtpWhenUserNotFound() {
        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(otpStrategyService);
        when(otpStrategyService.getValid(any())).thenReturn(OneTimePassword.builder().id(99L).build());
        when(userDetailsService.loadUserByEmailOnly("missing@example.com"))
                .thenThrow(new AppException(ResultCode.USER_NOT_EXIT));

        assertAppException(() -> service.loginByCode(codeParams("missing@example.com", "123456")),
                ResultCode.USER_NOT_EXIT, ResultCode.USER_NOT_EXIT.getMsg());

        verify(otpStrategyService, never()).use(any());
        verifyNoInteractions(refreshSessionStore);
    }

    @Test
    void shouldRejectLoginByCodeWithoutConsumingOtpWhenPendingGroupApplication() {
        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(otpStrategyService);
        when(otpStrategyService.getValid(any())).thenReturn(OneTimePassword.builder().id(99L).build());
        when(userDetailsService.loadUserByEmailOnly("pending@example.com"))
                .thenThrow(new AppException(ResultCode.OPERATION_FAIL, "入组申请审批中，请耐心等待"));

        assertAppException(() -> service.loginByCode(codeParams("pending@example.com", "123456")),
                ResultCode.OPERATION_FAIL, "操作失败，入组申请审批中，请耐心等待");

        verify(otpStrategyService, never()).use(any());
        verifyNoInteractions(refreshSessionStore);
    }

    @Test
    void shouldRejectLoginByCodeWithoutConsumingOtpWhenAccountDisabled() {
        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(otpStrategyService);
        when(otpStrategyService.getValid(any())).thenReturn(OneTimePassword.builder().id(99L).build());
        when(userDetailsService.loadUserByEmailOnly("disabled@example.com")).thenReturn(disabledUser());

        assertAppException(() -> service.loginByCode(codeParams("disabled@example.com", "123456")),
                ResultCode.OPERATION_FAIL, "操作失败，账号已被禁用");

        verify(otpStrategyService, never()).use(any());
        verifyNoInteractions(refreshSessionStore, redisTemplate);
    }

    @Test
    void shouldRevokeOnlyCurrentDeviceOnLogout() {
        when(jwtUtil.getRemainingTimeSeconds("tok")).thenReturn(30L);
        when(jwtUtil.parseAllowingExpiry("tok")).thenReturn(claims);
        when(claims.get("sid", String.class)).thenReturn("sid-1");

        service.logout(SessionLogoutParamsBO.builder().userId(7L).token("tok").build());

        verify(tokenBlacklistService).addToBlacklist("tok", TokenType.User, 7L, "用户登出", 30L);
        verify(refreshSessionStore).deleteOne("sid-1", 7L);
        verify(redisTemplate, never()).delete(anyString());
    }

    @Test
    void shouldRejectMissingTokenAndSkipSessionDeletionWhenClaimsUnreadableOrSidBlank() {
        assertAppException(() -> service.logout(SessionLogoutParamsBO.builder().userId(7L).token(null).build()),
                ResultCode.UNAUTHORIZED, ResultCode.UNAUTHORIZED.getMsg());

        when(jwtUtil.getRemainingTimeSeconds("bad")).thenReturn(0L);
        when(jwtUtil.parseAllowingExpiry("bad")).thenReturn(null);
        service.logout(SessionLogoutParamsBO.builder().userId(7L).token("bad").build());

        when(jwtUtil.getRemainingTimeSeconds("no-sid")).thenReturn(10L);
        when(jwtUtil.parseAllowingExpiry("no-sid")).thenReturn(claims);
        when(claims.get("sid", String.class)).thenReturn(" ");
        service.logout(SessionLogoutParamsBO.builder().userId(7L).token("no-sid").build());

        verify(refreshSessionStore, never()).deleteOne(anyString(), eq(7L));
    }

    @Test
    void shouldRefreshSessionAndUpdateLoginCache() {
        when(clock.millis()).thenReturn(10L);
        when(jwtUtil.getRefreshExpirationSeconds()).thenReturn(120L);
        when(jwtUtil.getRefreshGraceSeconds()).thenReturn(1L);
        when(jwtUtil.getUserAccessExpirationSeconds()).thenReturn(15L);
        when(jwtUtil.generateAccessToken(7L, "sid-1")).thenReturn("new-access");
        when(userDetailsService.loadUserById(7L)).thenReturn(enabledUser());
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(refreshSessionStore.exchange(eq("old-refresh"), eq(10L), eq(1000L), eq(Duration.ofSeconds(120)), any()))
                .thenAnswer(invocation -> RefreshStatus.exchanged(
                        invocation.getArgument(4, RefreshSessionStore.RefreshIssuer.class).issue(7L, "sid-1")));

        SessionRefreshResultBO result = service.refresh("old-refresh");

        assertThat(result.getToken()).isEqualTo("new-access");
        assertThat(result.getRefreshToken()).isNotBlank();
        verify(valueOperations).set(eq(RedisConstants.LOGIN_USER + 7L), any(LoginSessionCacheBO.class),
                eq(15L), eq(TimeUnit.SECONDS));
    }

    @Test
    void shouldRejectRefreshWhenUserMissingOrDisabled() {
        when(clock.millis()).thenReturn(10L);
        when(jwtUtil.getRefreshExpirationSeconds()).thenReturn(120L);
        when(jwtUtil.getRefreshGraceSeconds()).thenReturn(1L);
        when(userDetailsService.loadUserById(7L))
                .thenThrow(new AppException(ResultCode.USER_NOT_EXIT))
                .thenReturn(disabledUser());
        when(refreshSessionStore.exchange(any(), eq(10L), eq(1000L), eq(Duration.ofSeconds(120)), any()))
                .thenAnswer(invocation -> {
                    invocation.getArgument(4, RefreshSessionStore.RefreshIssuer.class).issue(7L, "sid-1");
                    return RefreshStatus.revoked();
                });

        assertThatThrownBy(() -> service.refresh("refresh")).isInstanceOf(AccountUnavailableException.class);
        assertThatThrownBy(() -> service.refresh("refresh")).isInstanceOf(AccountUnavailableException.class);
    }

    @Test
    void shouldRejectRefreshWhenExchangeFailsOrReturnsNullPayload() {
        when(clock.millis()).thenReturn(10L);
        when(jwtUtil.getRefreshExpirationSeconds()).thenReturn(120L);
        when(jwtUtil.getRefreshGraceSeconds()).thenReturn(1L);
        when(refreshSessionStore.exchange(any(), eq(10L), eq(1000L), eq(Duration.ofSeconds(120)), any()))
                .thenReturn(RefreshStatus.revoked(), RefreshStatus.exchanged(null));

        assertAppException(() -> service.refresh("revoked"), ResultCode.UNAUTHORIZED, ResultCode.UNAUTHORIZED.getMsg());
        assertAppException(() -> service.refresh("empty"), ResultCode.UNAUTHORIZED, ResultCode.UNAUTHORIZED.getMsg());
    }

    @Test
    void shouldRevokeRefreshSessionsAndClearUserSessionCache() {
        when(clock.millis()).thenReturn(10L);
        when(jwtUtil.getRefreshExpirationSeconds()).thenReturn(120L);

        service.revokeRefreshSessions(7L);
        service.clearUserSessionCache(7L);

        verify(refreshSessionStore).revoke(7L, 10L, Duration.ofSeconds(120));
        verify(redisTemplate).delete(RedisConstants.LOGIN_USER + 7L);
    }

    private void assertAppException(ThrowingCallable action, ResultCode code, String msg) {
        assertThatThrownBy(action)
                .isInstanceOf(AppException.class)
                .extracting("code", "msg")
                .containsExactly(code.getCode(), msg);
    }

    private SessionLoginByPwdParamsBO pwdParams(String username, String password) {
        return SessionLoginByPwdParamsBO.builder().username(username).password(password).build();
    }

    private SessionLoginByCodeParamsBO codeParams(String email, String code) {
        return SessionLoginByCodeParamsBO.builder().email(email).code(code).build();
    }

    private UserDetailImpl enabledUser() {
        return UserDetailImpl.builder()
                .id(7L).username("user").email("user@example.com")
                .password("encoded-pwd").status(Status.ENABLED).build();
    }

    private UserDetailImpl disabledUser() {
        return UserDetailImpl.builder()
                .id(7L).username("disabled").email("disabled@example.com")
                .password("encoded-pwd").status(Status.DISABLED).build();
    }

    private void stubSessionIssuance(String orgRole, boolean generateRefreshToken) {
        when(clock.millis()).thenReturn(10L);
        when(jwtUtil.getRefreshExpirationSeconds()).thenReturn(120L);
        when(jwtUtil.getUserAccessExpirationSeconds()).thenReturn(15L);
        if (generateRefreshToken) {
            when(refreshSessionStore.create(eq(7L), eq(10L), eq(Duration.ofSeconds(120)), any())).thenAnswer(invocation -> {
                Supplier<String> tokens = invocation.getArgument(3);
                return new CreatedRefresh("sid-1", tokens.get());
            });
        } else {
            when(refreshSessionStore.create(eq(7L), eq(10L), eq(Duration.ofSeconds(120)), any()))
                    .thenReturn(new CreatedRefresh("sid-1", "refresh"));
        }
        when(jwtUtil.generateAccessToken(7L, "sid-1")).thenReturn("token");
        when(organizationMembershipService.findDefault(7L)).thenReturn(new DefaultOrganizationResultBO(11L, orgRole));
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    }
}
