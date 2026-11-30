package online.longlian.app.infra.event;

import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 标准化领域事件对象。
 */
@Getter
@Builder
public class DomainEvent {
    private final Long id;
    private final Long orgId;
    private final String eventType;
    private final Long actorId;
    private final String actorNickname;
    private final String resourceType;
    private final Long resourceId;
    private final Map<String, Object> payload;
    private final LocalDateTime occurredAt;
}
