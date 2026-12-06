package online.longlian.app.infra.ratelimit;

/**
 * 开放接口单次限流判定结果，供过滤器写入标准限流响应头。
 */
public record OpenApiRateLimitResult(boolean allowed, long limit, long remaining, long retryAfterSeconds) {
}
