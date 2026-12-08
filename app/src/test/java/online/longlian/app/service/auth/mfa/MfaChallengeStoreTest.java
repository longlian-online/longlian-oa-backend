package online.longlian.app.service.auth.mfa;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.properties.MfaProperties;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MfaChallengeStoreTest {

    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> valueOps;

    private MfaProperties properties;
    private ObjectMapper objectMapper;
    private MfaChallengeStore store;

    @BeforeEach
    void setUp() {
        properties = new MfaProperties();
        properties.setChallengeMaxAttempts(2);
        properties.setRateLimitMaxFailures(3);
        objectMapper = new ObjectMapper();
        store = new MfaChallengeStore(
                redisTemplate,
                objectMapper,
                properties,
                Clock.fixed(Instant.ofEpochSecond(1_700_000_000L), ZoneOffset.UTC)
        );
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
    }

    @Test
    void shouldCreateReadAndExpireChallengeOnMaxFailures() throws Exception {
        String token = store.createChallenge(MfaSubjectType.USER, 10L, List.of("TOTP", "RECOVERY_CODE"));
        assertThat(token).isNotBlank();
        verify(valueOps).set(eq("mfa:challenge:" + token), anyString(), eq(Duration.ofSeconds(300)));

        MfaChallengeStore.ChallengeState state = MfaChallengeStore.ChallengeState.builder()
                .subjectType("USER").subjectId(10L).methods(List.of("TOTP")).failCount(0).build();
        when(valueOps.get("mfa:challenge:" + token)).thenReturn(objectMapper.writeValueAsString(state));
        MfaChallengeStore.ChallengeState loaded = store.getChallenge(token);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getSubjectId()).isEqualTo(10L);

        // First failure increments failCount (remaining TTL > 0)
        when(redisTemplate.getExpire("mfa:challenge:" + token)).thenReturn(120L);
        store.recordChallengeFailure(token, loaded);
        assertThat(loaded.getFailCount()).isEqualTo(1);
        verify(valueOps).set(eq("mfa:challenge:" + token), anyString(), eq(Duration.ofSeconds(120)));

        // Second failure reaches maxAttempts (2) and deletes challenge
        store.recordChallengeFailure(token, loaded);
        verify(redisTemplate).delete("mfa:challenge:" + token);

        // Missing key returns null
        when(valueOps.get("mfa:challenge:missing")).thenReturn(null);
        assertThat(store.getChallenge("missing")).isNull();

        // Corrupted JSON deletes key and returns null
        when(valueOps.get("mfa:challenge:bad")).thenReturn("{invalid");
        assertThat(store.getChallenge("bad")).isNull();
        verify(redisTemplate).delete("mfa:challenge:bad");

        // Serialization failure throws IllegalStateException
        ObjectMapper failingMapper = mock(ObjectMapper.class);
        when(failingMapper.writeValueAsString(any())).thenThrow(new JsonProcessingException("boom") {});
        MfaChallengeStore failingStore = new MfaChallengeStore(
                redisTemplate,
                failingMapper,
                properties,
                Clock.fixed(Instant.ofEpochSecond(1_700_000_000L), ZoneOffset.UTC)
        );
        assertThatThrownBy(() -> failingStore.createChallenge(MfaSubjectType.USER, 10L, List.of("TOTP")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldManageSetupReplayAndRateLimiting() throws Exception {
        String setupToken = store.savePendingTotpSetup(MfaSubjectType.ADMIN, 1L, "cipher");
        assertThat(setupToken).isNotBlank();
        MfaChallengeStore.SetupState setup = MfaChallengeStore.SetupState.builder()
                .setupToken(setupToken).secretCiphertext("cipher").build();
        when(valueOps.get("mfa:setup:ADMIN:1")).thenReturn(objectMapper.writeValueAsString(setup));
        assertThat(store.getPendingTotpSetup(MfaSubjectType.ADMIN, 1L).getSecretCiphertext()).isEqualTo("cipher");

        store.deletePendingTotpSetup(MfaSubjectType.ADMIN, 1L);
        verify(redisTemplate).delete("mfa:setup:ADMIN:1");

        when(valueOps.setIfAbsent("mfa:totp:used:USER:7:56666666", "1", Duration.ofSeconds(90)))
                .thenReturn(true, false);
        assertThat(store.markTotpStepUsed(MfaSubjectType.USER, 7L, 56_666_666L)).isTrue();
        assertThat(store.markTotpStepUsed(MfaSubjectType.USER, 7L, 56_666_666L)).isFalse();

        // Rate limit
        when(valueOps.get("mfa:fail:USER:7")).thenReturn(null, "not-a-number", "2", "3");
        store.assertNotRateLimited(MfaSubjectType.USER, 7L);
        store.assertNotRateLimited(MfaSubjectType.USER, 7L);
        store.assertNotRateLimited(MfaSubjectType.USER, 7L);
        assertThatThrownBy(() -> store.assertNotRateLimited(MfaSubjectType.USER, 7L))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        when(valueOps.increment("mfa:fail:USER:7")).thenReturn(1L);
        store.recordSubjectFailure(MfaSubjectType.USER, 7L);
        verify(redisTemplate).expire("mfa:fail:USER:7", Duration.ofSeconds(900));

        store.clearSubjectFailures(MfaSubjectType.USER, 7L);
        verify(redisTemplate).delete("mfa:fail:USER:7");
    }
}
