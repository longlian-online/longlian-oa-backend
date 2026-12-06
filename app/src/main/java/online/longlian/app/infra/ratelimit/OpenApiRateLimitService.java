package online.longlian.app.infra.ratelimit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.properties.OpenApiProperties;
import org.redisson.api.RRateLimiter;
import org.redisson.api.RateType;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * 开放接口按密钥限流。Redis 故障按 standard.md「Redis 仅加速」降级放行并告警，
 * 不因限流组件故障拒绝全部外部流量。
 * <p>
 * 键名包含当前每分钟配额，调整 rateLimitPerMinute 后自动切换新桶，无需手动清理旧键；
 * 每次访问刷新桶 TTL（2 分钟），避免已吊销或长期闲置密钥在 Redis 中无限累积。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OpenApiRateLimitService {

    private static final String RATE_LIMIT_KEY_PREFIX = "open:rate:";
    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final Duration KEY_TTL = Duration.ofMinutes(2);

    private final RedissonClient redissonClient;
    private final OpenApiProperties openApiProperties;

    public OpenApiRateLimitResult checkAndAcquire(long keyId) {
        long limit = openApiProperties.getRateLimitPerMinute();
        try {
            RRateLimiter limiter = redissonClient.getRateLimiter(RATE_LIMIT_KEY_PREFIX + keyId + ":" + limit);
            limiter.trySetRate(RateType.OVERALL, limit, WINDOW);
            boolean allowed = limiter.tryAcquire(1);
            limiter.expire(KEY_TTL);
            long remaining = Math.max(0L, limiter.availablePermits());
            return new OpenApiRateLimitResult(allowed, limit, remaining, allowed ? 0L : WINDOW.toSeconds());
        } catch (RuntimeException e) {
            log.warn("开放接口限流不可用，降级放行 | keyId={}", keyId, e);
            return new OpenApiRateLimitResult(true, limit, limit, 0L);
        }
    }

    public boolean tryAcquire(long keyId) {
        return checkAndAcquire(keyId).allowed();
    }
}
