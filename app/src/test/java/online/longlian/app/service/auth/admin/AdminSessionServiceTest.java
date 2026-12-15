package online.longlian.app.service.auth.admin;

import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.common.enumeration.MfaVerifyMethod;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.JwtUtil;
import online.longlian.app.mapper.AdminMapper;
import online.longlian.app.pojo.bo.admin.AdminLogoutParamsBO;
import online.longlian.app.pojo.bo.auth.MfaChallengeVerifiedBO;
import online.longlian.app.service.auth.TokenBlacklistService;
import online.longlian.app.service.auth.mfa.MfaService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminSessionServiceTest {

    @Mock
    private AdminMapper adminMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtUtil jwtUtil;
    @Mock
    private TokenBlacklistService tokenBlacklistService;
    @Mock
    private MfaService mfaService;

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-11-29T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void shouldRejectNullTokenOnLogout() {
        AdminSessionService sessionService = new AdminSessionService(
                adminMapper, passwordEncoder, jwtUtil, tokenBlacklistService, mfaService, fixedClock);
        assertThatThrownBy(() -> sessionService.logout(AdminLogoutParamsBO.builder().token(null).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.UNAUTHORIZED.getCode());
    }

    @Test
    void shouldRejectVerifyMfaLoginWhenAdminNotFound() {
        AdminSessionService sessionService = new AdminSessionService(
                adminMapper, passwordEncoder, jwtUtil, tokenBlacklistService, mfaService, fixedClock);
        when(mfaService.verifyLoginChallenge(MfaSubjectType.ADMIN, "tok", MfaVerifyMethod.TOTP, "123456"))
                .thenReturn(MfaChallengeVerifiedBO.builder()
                        .subjectType(MfaSubjectType.ADMIN)
                        .subjectId(99L)
                        .build());
        when(adminMapper.selectById(99L)).thenReturn(null);

        assertThatThrownBy(() -> sessionService.verifyMfaLogin("tok", MfaVerifyMethod.TOTP, "123456"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.USER_NOT_EXIT.getCode());
    }
}
