package online.longlian.app.usecase.webhook;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.infra.event.DomainEvent;
import online.longlian.app.infra.outbox.OutboxService;
import org.springframework.context.event.EventListener;
import online.longlian.app.mapper.WebhookDeliveryMapper;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.pojo.entity.WebhookDelivery;
import online.longlian.app.service.webhook.WebhookEndpointCache;
import online.longlian.common.enumeration.OutboxMessageStatus;
import online.longlian.common.enumeration.OutboxMessageType;
import online.longlian.common.enumeration.WebhookDeliveryStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 监听领域事件并按组织订阅关系生成 Webhook 投递记录与 Outbox 任务（同事务落库）。
 */
@Component
@RequiredArgsConstructor
public class OrgWebhookEventSubscriber {

    private final WebhookEndpointCache endpointCache;
    private final WebhookDeliveryMapper deliveryMapper;
    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @EventListener
    public void onEvent(DomainEvent event) {
        if (event.getOrgId() == null) {
            return;
        }
        List<Long> endpointIds = endpointCache.findMatchingEnabledEndpointIds(event.getOrgId(), event.getEventType());
        if (endpointIds.isEmpty()) {
            return;
        }

        LocalDateTime now = LocalDateTime.now(clock);
        List<OutboxMessage> outboxMessages = new ArrayList<>(endpointIds.size());
        for (Long endpointId : endpointIds) {
            Long deliveryId = IdWorker.getId();
            WebhookDelivery delivery = WebhookDelivery.builder()
                    .id(deliveryId)
                    .orgId(event.getOrgId())
                    .endpointId(endpointId)
                    .domainEventId(event.getId())
                    .eventType(event.getEventType())
                    .status(WebhookDeliveryStatus.PENDING)
                    .attemptCount(0)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
            deliveryMapper.insert(delivery);

            outboxMessages.add(OutboxMessage.builder()
                    .type(OutboxMessageType.ORG_WEBHOOK)
                    .dedupeKey(Long.toString(deliveryId))
                    .payload(serializeOutboxPayload(deliveryId, event.getOrgId()))
                    .status(OutboxMessageStatus.PENDING)
                    .attemptCount(0)
                    .availableAt(now)
                    .createdAt(now)
                    .updatedAt(now)
                    .build());
        }
        outboxService.enqueueAll(outboxMessages);
    }

    private String serializeOutboxPayload(Long deliveryId, Long orgId) {
        try {
            return objectMapper.writeValueAsString(new OrgWebhookOutboxPayload(deliveryId, orgId));
        } catch (JsonProcessingException exception) { // skipcq: TCV-001 标量 record 序列化不会失败
            throw new IllegalStateException("Webhook outbox payload 序列化失败", exception); // skipcq: TCV-001
        }
    }
}
