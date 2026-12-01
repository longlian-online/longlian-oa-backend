package online.longlian.app.infra.outbox;

import online.longlian.app.pojo.entity.OutboxMessage;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Outbox 重试策略：根据已尝试次数与消息创建时间计算下一次重试时间，返回 empty 表示停止重试。
 */
@FunctionalInterface
public interface OutboxRetryPolicy {

    int DEFAULT_MAX_ATTEMPTS = 5;

    OutboxRetryPolicy DEFAULT = (message, executeTime) -> {
        int attempt = message.getAttemptCount();
        if (attempt >= DEFAULT_MAX_ATTEMPTS) {
            return Optional.empty();
        }
        int minutes = switch (attempt) {
            case 1 -> 1;
            case 2 -> 5;
            case 3 -> 15;
            case 4 -> 60;
            default -> throw new IllegalStateException("outbox 重试次数无效");
        };
        return Optional.of(executeTime.plusMinutes(minutes));
    };

    Optional<LocalDateTime> nextRetryAt(OutboxMessage message, LocalDateTime executeTime);

    /**
     * 退避重试最长持续 7 天，退避间隔封顶 6 小时（1m -> 5m -> 15m -> 60m -> 3h -> 6h ...）。
     */
    static OutboxRetryPolicy sevenDaysCappedSixHours(Duration maxWindow) {
        return (message, executeTime) -> {
            LocalDateTime createdAt = message.getCreatedAt();
            if (createdAt == null) {
                return Optional.empty();
            }
            Duration delay = switch (message.getAttemptCount()) {
                case 1 -> Duration.ofMinutes(1);
                case 2 -> Duration.ofMinutes(5);
                case 3 -> Duration.ofMinutes(15);
                case 4 -> Duration.ofMinutes(60);
                case 5 -> Duration.ofHours(3);
                default -> Duration.ofHours(6);
            };
            LocalDateTime next = executeTime.plus(delay);
            LocalDateTime deadline = createdAt.plus(maxWindow);
            if (next.isAfter(deadline)) {
                return Optional.empty();
            }
            return Optional.of(next);
        };
    }
}
