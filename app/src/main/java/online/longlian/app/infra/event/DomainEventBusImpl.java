package online.longlian.app.infra.event;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.DomainEventMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class DomainEventBusImpl implements DomainEventBus {

    private final DomainEventMapper domainEventMapper;
    private final List<DomainEventSubscriber> subscribers;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void publish(DomainEvent event) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime occurredAt = event.getOccurredAt() != null ? event.getOccurredAt() : now;
        Long eventId = event.getId() != null ? event.getId() : IdWorker.getId();
        Map<String, Object> payload = event.getPayload() != null ? event.getPayload() : Map.of();

        online.longlian.app.pojo.entity.DomainEvent entity = online.longlian.app.pojo.entity.DomainEvent.builder()
                .id(eventId)
                .orgId(event.getOrgId())
                .eventType(event.getEventType())
                .actorId(event.getActorId())
                .actorNickname(event.getActorNickname())
                .resourceType(event.getResourceType())
                .resourceId(event.getResourceId())
                .payload(serializePayload(payload))
                .occurredAt(occurredAt)
                .createdAt(now)
                .build();
        domainEventMapper.insert(entity);

        DomainEvent persisted = DomainEvent.builder()
                .id(eventId)
                .orgId(event.getOrgId())
                .eventType(event.getEventType())
                .actorId(event.getActorId())
                .actorNickname(event.getActorNickname())
                .resourceType(event.getResourceType())
                .resourceId(event.getResourceId())
                .payload(payload)
                .occurredAt(occurredAt)
                .build();

        for (DomainEventSubscriber subscriber : subscribers) {
            subscriber.onEvent(persisted);
        }
    }

    private String serializePayload(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("领域事件 payload 序列化失败", exception);
        }
    }
}
