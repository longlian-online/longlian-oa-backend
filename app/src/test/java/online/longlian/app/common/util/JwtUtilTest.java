package online.longlian.app.common.util;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtUtilTest {
    @Test
    void shouldRejectPlaceholderOrBlankSecretInProductionProfile() {
        Clock clock = Clock.fixed(Instant.parse("2026-09-14T00:00:00Z"), ZoneOffset.UTC);
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");

        JwtUtil placeholderJwt = new JwtUtil(clock);
        ReflectionTestUtils.setField(placeholderJwt, "environment", prodEnv);
        ReflectionTestUtils.setField(placeholderJwt, "secret", JwtUtil.EXAMPLE_PLACEHOLDER_SECRET);
        assertThatThrownBy(placeholderJwt::init)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("jwt.secret");

        JwtUtil blankJwt = new JwtUtil(clock);
        ReflectionTestUtils.setField(blankJwt, "environment", prodEnv);
        ReflectionTestUtils.setField(blankJwt, "secret", "   ");
        assertThatThrownBy(blankJwt::init)
                .isInstanceOf(IllegalStateException.class);

        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");
        JwtUtil devJwt = new JwtUtil(clock);
        ReflectionTestUtils.setField(devJwt, "environment", devEnv);
        ReflectionTestUtils.setField(devJwt, "secret", JwtUtil.EXAMPLE_PLACEHOLDER_SECRET);
        ReflectionTestUtils.setField(devJwt, "expiration", 60);
        devJwt.init();
        assertThat(devJwt.generateToken(1L, "user")).isNotBlank();
    }

    /** 同一毫秒内的两次登录也必须生成可独立吊销的 token。 */
    @Test
    void shouldIssueUniqueTokensWithPreciseIssuedAt() {
        Clock clock = Clock.fixed(Instant.parse("2026-09-14T00:00:00.123Z"), ZoneOffset.UTC);
        JwtUtil jwt = new JwtUtil(clock);
        ReflectionTestUtils.setField(jwt, "secret", "test-jwt-secret-at-least-32-bytes-long");
        ReflectionTestUtils.setField(jwt, "expiration", 60);
        jwt.init();
        String first = jwt.generateToken(1L, "user");
        String second = jwt.generateToken(1L, "user");
        assertThat(first).isNotEqualTo(second);
        assertThat(jwt.parseToken(first).get("issuedAtMillis", Long.class)).isEqualTo(clock.millis());
        assertThat(jwt.parseToken(first).getId()).isNotEqualTo(jwt.parseToken(second).getId());
        assertThat(jwt.getRemainingTimeSeconds(first)).isEqualTo(60);
    }

    @Test
    void shouldReadExpiredClaimsAndRejectInvalidTokens() {
        Clock clock = Clock.fixed(Instant.parse("2026-09-14T00:00:00Z"), ZoneOffset.UTC);
        JwtUtil jwt = new JwtUtil(clock);
        ReflectionTestUtils.setField(jwt, "secret", "test-jwt-secret-at-least-32-bytes-long");
        ReflectionTestUtils.setField(jwt, "expiration", 60);
        jwt.init();

        String expired = jwt.generateToken(1L, "user", "access", "sid", -5);
        assertThat(jwt.parseAllowingExpiry(expired).getSubject()).isEqualTo("1");
        assertThat(jwt.parseAllowingExpiry(expired).get("sid", String.class)).isEqualTo("sid");
        assertThat(jwt.parseAllowingExpiry("not-a-token")).isNull();
    }
}
