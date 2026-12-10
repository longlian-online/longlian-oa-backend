package online.longlian.app.service.auth.session;

import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.constants.RedisConstants;
import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.common.enumeration.MfaVerifyMethod;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.UserDetailImpl;
import online.longlian.app.common.security.UserDetailsServiceImpl;
import online.longlian.app.common.util.JwtUtil;
import online.longlian.app.infra.otp.OTPServiceFactory;
import online.longlian.app.infra.otp.OTPStrategyService;
import online.longlian.app.pojo.bo.auth.MfaChallengeBO;
import online.longlian.app.pojo.bo.auth.MfaChallengeVerifiedBO;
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
import online.longlian.app.service.auth.RefreshSessionStore.RefreshExchange;
import online.longlian.app.service.auth.RefreshSessionStore.RefreshStatus;
import online.longlian.app.service.auth.TokenBlacklistService;
import online.longlian.app.service.auth.mfa.MfaService;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.common.enumeration.EmailVerifyBusinessType;
import online.longlian.common.enumeration.OTPType;
import online.longlian.common.enumeration.TokenType;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class SessionService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final TokenBlacklistService tokenBlacklistService;
    private final PasswordEncoder passwordEncoder;
    private final OTPServiceFactory otpServiceFactory;
    private final RedisTemplate<String, Object> redisTemplate;
    private final JwtUtil jwtUtil;
    private final OrganizationMembershipService organizationMembershipService;
    private final RefreshSessionStore refreshSessionStore;
    private final UserDetailsServiceImpl userDetailsService;
    private final MfaService mfaService;
    private final Clock clock;

    public SessionLoginResultBO loginByPwd(SessionLoginByPwdParamsBO params) {
        UserDetailImpl userDetail = requireEnabledUser(
                userDetailsService.loadUserByUsernameOnly(params.getUsername())
        );
        if (!passwordEncoder.matches(params.getPassword(), userDetail.getPassword())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "账号或密码错误");
        }
        return finishPrimaryAuth(userDetail);
    }

    public SessionLoginResultBO loginByCode(SessionLoginByCodeParamsBO params) {
        OTPStrategyService otpStrategyService = otpServiceFactory.get(OTPType.EmailVerify);
        OneTimePassword oneTimePassword = otpStrategyService.getValid(
                OTPValidateContextBO.builder()
                        .code(params.getCode())
                        .target(params.getEmail())
                        .businessType(EmailVerifyBusinessType.LOGIN)
                        .build()
        );

        UserDetailImpl userDetail = requireEnabledUser(
                userDetailsService.loadUserByEmailOnly(params.getEmail())
        );
        otpStrategyService.use(OTPUseContextBO.builder().otpId(oneTimePassword.getId()).build());
        return finishPrimaryAuth(userDetail);
    }

    public SessionLoginResultBO verifyMfaLogin(String challengeToken, MfaVerifyMethod method, String code) {
        MfaChallengeVerifiedBO verified = mfaService.verifyLoginChallenge(MfaSubjectType.USER, challengeToken, method, code);
        UserDetailImpl userDetail = requireEnabledUser(userDetailsService.loadUserById(verified.getSubjectId()));
        SessionLoginResultBO result = doLogin(userDetail);
        result.setRemainingRecoveryCodes(verified.getRemainingRecoveryCodes());
        return result;
    }

    public SessionLoginResultBO reissueSessionAfterRevocation(Long userId, String reason) {
        long cutoffMillis = clock.millis() - 1;
        refreshSessionStore.revoke(userId, cutoffMillis, Duration.ofSeconds(jwtUtil.getRefreshExpirationSeconds()));
        tokenBlacklistService.blacklistUserTokensBefore(TokenType.User, userId, cutoffMillis, reason);
        UserDetailImpl userDetail = requireEnabledUser(userDetailsService.loadUserById(userId));
        return doLogin(userDetail);
    }

    private SessionLoginResultBO finishPrimaryAuth(UserDetailImpl userDetail) {
        MfaChallengeBO challenge = mfaService.createLoginChallenge(MfaSubjectType.USER, userDetail.getId());
        if (challenge != null) {
            return SessionLoginResultBO.builder()
                    .mfaRequired(Boolean.TRUE)
                    .mfaChallengeToken(challenge.getChallengeToken())
                    .mfaMethods(challenge.getMethods())
                    .build();
        }
        return doLogin(userDetail);
    }

    public void logout(SessionLogoutParamsBO params) {
        if (params.getToken() == null) {
            throw new AppException(ResultCode.UNAUTHORIZED);
        }
        long remainingSeconds = jwtUtil.getRemainingTimeSeconds(params.getToken());
        tokenBlacklistService.addToBlacklist(params.getToken(), TokenType.User, params.getUserId(), "用户登出", remainingSeconds);
        Claims claims = jwtUtil.parseAllowingExpiry(params.getToken());
        if (claims == null) {
            return;
        }
        String sessionId = claims.get("sid", String.class);
        if (StringUtils.hasText(sessionId)) {
            refreshSessionStore.deleteOne(sessionId, params.getUserId());
        }
    }

    public SessionRefreshResultBO refresh(String refreshToken) {
        Duration ttl = Duration.ofSeconds(jwtUtil.getRefreshExpirationSeconds());
        RefreshStatus status = refreshSessionStore.exchange(
                refreshToken,
                clock.millis(),
                jwtUtil.getRefreshGraceSeconds() * 1000L,
                ttl,
                this::issueAccess
        );
        if (status.kind() != RefreshStatus.Kind.EXCHANGED || status.exchange() == null) {
            throw new AppException(ResultCode.UNAUTHORIZED);
        }
        return SessionRefreshResultBO.builder()
                .token(status.exchange().accessToken())
                .refreshToken(status.exchange().refreshToken())
                .build();
    }

    public void revokeRefreshSessions(Long userId) {
        refreshSessionStore.revoke(userId, clock.millis(), Duration.ofSeconds(jwtUtil.getRefreshExpirationSeconds()));
    }

    public void clearUserSessionCache(Long userId) {
        redisTemplate.delete(RedisConstants.LOGIN_USER + userId);
    }

    private UserDetailImpl requireEnabledUser(UserDetails userDetails) {
        UserDetailImpl userDetail = (UserDetailImpl) userDetails;
        if (!userDetail.isEnabled()) {
            throw new AppException(ResultCode.OPERATION_FAIL, "账号已被禁用");
        }
        return userDetail;
    }

    private SessionLoginResultBO doLogin(UserDetailImpl userDetail) {
        Long userId = userDetail.getId();
        CreatedRefresh created = refreshSessionStore.create(
                userId,
                clock.millis(),
                Duration.ofSeconds(jwtUtil.getRefreshExpirationSeconds()),
                this::newRefreshToken
        );
        String token = jwtUtil.generateAccessToken(userId, created.sessionId());

        DefaultOrganizationResultBO defaultOrganization = organizationMembershipService.findDefault(userId);
        cacheLoginSession(userDetail, jwtUtil.getUserAccessExpirationSeconds());

        return SessionLoginResultBO.builder()
                .userId(userId)
                .token(token)
                .refreshToken(created.refreshToken())
                .role(StringUtils.hasText(defaultOrganization.orgRole())
                        ? defaultOrganization.orgRole() : null)
                .defaultOrgId(defaultOrganization.orgId())
                .build();
    }

    private RefreshExchange issueAccess(long userId, String sessionId) {
        UserDetailImpl userDetail;
        try {
            userDetail = (UserDetailImpl) userDetailsService.loadUserById(userId);
        } catch (AppException e) {
            throw new AccountUnavailableException();
        }
        if (!userDetail.isEnabled()) {
            throw new AccountUnavailableException();
        }
        cacheLoginSession(userDetail, jwtUtil.getUserAccessExpirationSeconds());
        return new RefreshExchange(jwtUtil.generateAccessToken(userId, sessionId), newRefreshToken());
    }

    private String newRefreshToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void cacheLoginSession(UserDetailImpl userDetail, long ttlSeconds) {
        try {
            LoginSessionCacheBO sessionCacheBO = new LoginSessionCacheBO();
            BeanUtils.copyProperties(userDetail, sessionCacheBO);
            sessionCacheBO.setUserId(userDetail.getId());

            redisTemplate.opsForValue().set(
                    RedisConstants.LOGIN_USER + userDetail.getId(),
                    sessionCacheBO,
                    ttlSeconds,
                    TimeUnit.SECONDS
            );
        } catch (Exception e) {
            log.warn("缓存用户登录会话失败，userId={}", userDetail.getId(), e);
        }
    }
}
