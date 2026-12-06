package online.longlian.app.infra.ratelimit;

import online.longlian.app.common.properties.OpenApiProperties;
import org.junit.jupiter.api.Test;
import org.redisson.api.RRateLimiter;
import org.redisson.api.RateType;
import org.redisson.api.RedissonClient;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpenApiRateLimitServiceTest {

    @Test
    void shouldReturnAllowedResultWithRemainingAndSetTtl() {
        RedissonClient redisson = mock(RedissonClient.class);
        RRateLimiter limiter = mock(RRateLimiter.class);
        when(redisson.getRateLimiter("open:rate:7:60")).thenReturn(limiter);
        when(limiter.tryAcquire(1)).thenReturn(true);
        when(limiter.availablePermits()).thenReturn(59L);

        OpenApiRateLimitService service = new OpenApiRateLimitService(redisson, new OpenApiProperties());
        OpenApiRateLimitResult result = service.checkAndAcquire(7L);

        assertThat(result.allowed()).isTrue();
        assertThat(result.limit()).isEqualTo(60L);
        assertThat(result.remaining()).isEqualTo(59L);
        assertThat(result.retryAfterSeconds()).isZero();
        verify(limiter).trySetRate(RateType.OVERALL, 60L, Duration.ofMinutes(1));
        verify(limiter).expire(Duration.ofMinutes(2));
    }

    @Test
    void shouldReturnRejectedResultWithRetryAfterSeconds() {
        RedissonClient redisson = mock(RedissonClient.class);
        RRateLimiter limiter = mock(RRateLimiter.class);
        OpenApiProperties props = new OpenApiProperties();
        props.setRateLimitPerMinute(10);
        when(redisson.getRateLimiter("open:rate:8:10")).thenReturn(limiter);
        when(limiter.tryAcquire(1)).thenReturn(false);
        when(limiter.availablePermits()).thenReturn(0L);

        OpenApiRateLimitService service = new OpenApiRateLimitService(redisson, props);
        OpenApiRateLimitResult result = service.checkAndAcquire(8L);

        assertThat(result.allowed()).isFalse();
        assertThat(result.limit()).isEqualTo(10L);
        assertThat(result.remaining()).isZero();
        assertThat(result.retryAfterSeconds()).isEqualTo(60L);
    }

    @Test
    void shouldDegradeToAllowedWhenRedisFails() {
        RedissonClient redisson = mock(RedissonClient.class);
        when(redisson.getRateLimiter(anyString())).thenThrow(new RuntimeException("redis down"));

        OpenApiRateLimitService service = new OpenApiRateLimitService(redisson, new OpenApiProperties());
        OpenApiRateLimitResult result = service.checkAndAcquire(9L);

        assertThat(result.allowed()).isTrue();
        assertThat(result.limit()).isEqualTo(60L);
        assertThat(result.remaining()).isEqualTo(60L);
        assertThat(result.retryAfterSeconds()).isZero();
    }
}
