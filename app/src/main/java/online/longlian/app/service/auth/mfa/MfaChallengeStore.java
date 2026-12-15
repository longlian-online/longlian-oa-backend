package online.longlian.app.service.auth.mfa;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.properties.MfaProperties;
import online.longlian.app.common.result.ResultCode;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;

/**
 * MFA Redis 状态存储：登录临时挑战、待确认 TOTP 绑定、时间步长防重放、账号级失败限流。
 */
@Component
@RequiredArgsConstructor
class MfaChallengeStore {

    private static final int TOKEN_BYTES = 32;
    private static final Duration TOTP_REPLAY_TTL = Duration.ofSeconds(90);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final MfaProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    String createChallenge(MfaSubjectType subjectType, Long subjectId, List<String> methods) {
        String token = generateToken();
        ChallengeState state = ChallengeState.builder()
                .subjectType(subjectType.name())
                .subjectId(subjectId)
                .methods(methods)
                .failCount(0)
                .issuedAtMillis(clock.millis())
                .build();
        writeJson(challengeKey(token), state, Duration.ofSeconds(properties.getChallengeTtlSeconds()));
        return token;
    }

    ChallengeState getChallenge(String challengeToken) {
        return readJson(challengeKey(challengeToken), ChallengeState.class);
    }

    void recordChallengeFailure(String challengeToken, ChallengeState state) {
        int nextFail = state.getFailCount() + 1;
        if (nextFail >= properties.getChallengeMaxAttempts()) {
            deleteChallenge(challengeToken);
            return;
        }
        state.setFailCount(nextFail);
        Long remainingSeconds = redisTemplate.getExpire(challengeKey(challengeToken));
        long ttl = (remainingSeconds != null && remainingSeconds > 0)
                ? remainingSeconds
                : properties.getChallengeTtlSeconds();
        writeJson(challengeKey(challengeToken), state, Duration.ofSeconds(ttl));
    }

    void deleteChallenge(String challengeToken) {
        redisTemplate.delete(challengeKey(challengeToken));
    }

    String savePendingTotpSetup(MfaSubjectType subjectType, Long subjectId, String secretCiphertext) {
        String setupToken = generateToken();
        SetupState state = SetupState.builder()
                .setupToken(setupToken)
                .secretCiphertext(secretCiphertext)
                .build();
        writeJson(setupKey(subjectType, subjectId), state, Duration.ofSeconds(properties.getSetupTtlSeconds()));
        return setupToken;
    }

    SetupState getPendingTotpSetup(MfaSubjectType subjectType, Long subjectId) {
        return readJson(setupKey(subjectType, subjectId), SetupState.class);
    }

    void deletePendingTotpSetup(MfaSubjectType subjectType, Long subjectId) {
        redisTemplate.delete(setupKey(subjectType, subjectId));
    }

    /**
     * 原子标记该时间步长已使用，返回 false 表示重放。
     */
    boolean markTotpStepUsed(MfaSubjectType subjectType, Long subjectId, long timeStep) {
        String key = "mfa:totp:used:" + subjectType.name() + ":" + subjectId + ":" + timeStep;
        Boolean set = redisTemplate.opsForValue().setIfAbsent(key, "1", TOTP_REPLAY_TTL);
        return Boolean.TRUE.equals(set);
    }

    void assertNotRateLimited(MfaSubjectType subjectType, Long subjectId) {
        String raw = redisTemplate.opsForValue().get(failRateKey(subjectType, subjectId));
        if (raw == null) {
            return;
        }
        try {
            int count = Integer.parseInt(raw);
            if (count >= properties.getRateLimitMaxFailures()) {
                throw new AppException(ResultCode.OPERATION_FAIL, "验证失败次数过多，请稍后再试");
            }
        } catch (NumberFormatException ignored) {
            // 忽略异常脏值
        }
    }

    void recordSubjectFailure(MfaSubjectType subjectType, Long subjectId) {
        String key = failRateKey(subjectType, subjectId);
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redisTemplate.expire(key, Duration.ofSeconds(properties.getRateLimitWindowSeconds()));
        }
    }

    void clearSubjectFailures(MfaSubjectType subjectType, Long subjectId) {
        redisTemplate.delete(failRateKey(subjectType, subjectId));
    }

    private String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void writeJson(String key, Object value, Duration ttl) {
        try {
            redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(value), ttl);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("序列化 MFA 状态失败", exception);
        }
    }

    private <T> T readJson(String key, Class<T> type) {
        String raw = redisTemplate.opsForValue().get(key);
        if (raw == null) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, type);
        } catch (JsonProcessingException exception) {
            redisTemplate.delete(key);
            return null;
        }
    }

    private static String challengeKey(String token) {
        return "mfa:challenge:" + token;
    }

    private static String setupKey(MfaSubjectType subjectType, Long subjectId) {
        return "mfa:setup:" + subjectType.name() + ":" + subjectId;
    }

    private static String failRateKey(MfaSubjectType subjectType, Long subjectId) {
        return "mfa:fail:" + subjectType.name() + ":" + subjectId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    static class ChallengeState {
        private String subjectType;
        private Long subjectId;
        private List<String> methods;
        private int failCount;
        private long issuedAtMillis;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    static class SetupState {
        private String setupToken;
        private String secretCiphertext;
    }
}
