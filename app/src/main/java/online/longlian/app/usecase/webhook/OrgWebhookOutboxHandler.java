package online.longlian.app.usecase.webhook;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.properties.WebhookProperties;
import online.longlian.app.infra.outbox.OutboxHandler;
import online.longlian.app.infra.outbox.OutboxPermanentException;
import online.longlian.app.infra.outbox.OutboxRetryPolicy;
import online.longlian.app.infra.outbox.OutboxSkipException;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.infra.webhook.WebhookDeliveryClient;
import online.longlian.app.infra.webhook.WebhookHttpResult;
import online.longlian.app.mapper.DomainEventMapper;
import online.longlian.app.mapper.WebhookDeliveryMapper;
import online.longlian.app.mapper.WebhookEndpointMapper;
import online.longlian.app.pojo.bo.common.ResourceReadUrlExpiryBO;
import online.longlian.app.pojo.entity.DomainEvent;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.pojo.entity.WebhookDelivery;
import online.longlian.app.pojo.entity.WebhookEndpoint;
import online.longlian.common.enumeration.OutboxMessageType;
import online.longlian.common.enumeration.WebhookDeliveryStatus;
import online.longlian.common.enumeration.WebhookEndpointStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 组织级 Webhook Outbox 投递处理器：实时签发 7 天封面链接、SSRF 防护投递、退避重试与超 7 天自动熔断。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrgWebhookOutboxHandler implements OutboxHandler {

    private static final long COVER_URL_TTL_SECONDS = Duration.ofDays(7).toSeconds();
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };
    private static final int ERROR_LIMIT = 500;

    private final WebhookDeliveryMapper deliveryMapper;
    private final WebhookEndpointMapper endpointMapper;
    private final DomainEventMapper domainEventMapper;
    private final WebhookEndpointCache endpointCache;
    private final ResourceService resourceService;
    private final WebhookDeliveryClient deliveryClient;
    private final WebhookProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public OutboxMessageType type() {
        return OutboxMessageType.ORG_WEBHOOK;
    }

    @Override
    public OutboxRetryPolicy retryPolicy() {
        return OutboxRetryPolicy.sevenDaysCappedSixHours(Duration.ofDays(properties.getMaxRetryDays()));
    }

    @Override
    public void deliver(OutboxMessage message, LocalDateTime executeTime) {
        OrgWebhookOutboxPayload outboxPayload = parseOutboxPayload(message);
        WebhookDelivery delivery = deliveryMapper.selectById(outboxPayload.deliveryId());
        if (delivery == null) {
            throw new OutboxSkipException("投递记录不存在");
        }
        WebhookEndpoint endpoint = endpointMapper.selectById(delivery.getEndpointId());
        if (endpoint == null || endpoint.getStatus() != WebhookEndpointStatus.ENABLED) {
            markSkipped(delivery.getId(), executeTime, "端点已停用、熔断或删除");
            throw new OutboxSkipException("端点不可用，跳过投递");
        }
        DomainEvent domainEvent = domainEventMapper.selectById(delivery.getDomainEventId());
        if (domainEvent == null) {
            markFailed(delivery.getId(), delivery.getAttemptCount() + 1, null, null, null, "关联领域事件不存在", executeTime);
            throw new OutboxPermanentException("关联领域事件不存在");
        }

        String envelopeJson = buildEnvelopeJson(domainEvent);
        int nextAttempt = delivery.getAttemptCount() + 1;
        WebhookHttpResult result;
        try {
            result = deliveryClient.send(
                    endpoint.getUrl(),
                    endpoint.getSecretEncrypted(),
                    domainEvent.getEventType(),
                    Long.toString(delivery.getId()),
                    envelopeJson
            );
        } catch (IllegalArgumentException | SecurityException exception) {
            String error = truncate(exception.getMessage());
            markFailed(delivery.getId(), nextAttempt, null, null, null, error, executeTime);
            recordFailureAndCheckCircuitBreaker(endpoint, null, executeTime, true);
            throw new OutboxPermanentException(error);
        } catch (IOException | RuntimeException exception) {
            String error = truncate(exception.getMessage() != null ? exception.getMessage() : exception.getClass().getSimpleName());
            handleRetryableFailure(message, delivery, endpoint, nextAttempt, null, null, null, error, executeTime);
            throw new IllegalStateException(error, exception);
        }

        if (result.is2xx()) {
            deliveryMapper.update(null, new LambdaUpdateWrapper<WebhookDelivery>()
                    .set(WebhookDelivery::getStatus, WebhookDeliveryStatus.SENT)
                    .set(WebhookDelivery::getAttemptCount, nextAttempt)
                    .set(WebhookDelivery::getHttpStatus, result.statusCode())
                    .set(WebhookDelivery::getDurationMs, result.durationMs())
                    .set(WebhookDelivery::getResponseSnippet, result.responseSnippet())
                    .set(WebhookDelivery::getLastError, null)
                    .set(WebhookDelivery::getNextRetryAt, null)
                    .set(WebhookDelivery::getDeliveredAt, executeTime)
                    .set(WebhookDelivery::getUpdatedAt, executeTime)
                    .eq(WebhookDelivery::getId, delivery.getId()));
            endpointMapper.update(null, new LambdaUpdateWrapper<WebhookEndpoint>()
                    .set(WebhookEndpoint::getConsecutiveFailures, 0)
                    .set(WebhookEndpoint::getFirstFailureAt, null)
                    .set(WebhookEndpoint::getLastDeliveredAt, executeTime)
                    .set(WebhookEndpoint::getLastStatusCode, result.statusCode())
                    .set(WebhookEndpoint::getUpdatedAt, executeTime)
                    .eq(WebhookEndpoint::getId, endpoint.getId()));
            return;
        }

        String httpError = "HTTP " + result.statusCode();
        if (result.isRetryableStatus()) {
            handleRetryableFailure(message, delivery, endpoint, nextAttempt,
                    result.statusCode(), result.durationMs(), result.responseSnippet(), httpError, executeTime);
            throw new IllegalStateException(httpError);
        }

        markFailed(delivery.getId(), nextAttempt, result.statusCode(), result.durationMs(),
                result.responseSnippet(), httpError, executeTime);
        recordFailureAndCheckCircuitBreaker(endpoint, result.statusCode(), executeTime, false);
        throw new OutboxPermanentException(httpError);
    }

    private void handleRetryableFailure(OutboxMessage message, WebhookDelivery delivery, WebhookEndpoint endpoint,
                                        int nextAttempt, Integer httpStatus, Integer durationMs,
                                        String snippet, String error, LocalDateTime executeTime) {
        Optional<LocalDateTime> nextRetry = retryPolicy().nextRetryAt(message, executeTime);
        boolean windowExpired = nextRetry.isEmpty();
        deliveryMapper.update(null, new LambdaUpdateWrapper<WebhookDelivery>()
                .set(WebhookDelivery::getStatus, windowExpired ? WebhookDeliveryStatus.FAILED : WebhookDeliveryStatus.PENDING)
                .set(WebhookDelivery::getAttemptCount, nextAttempt)
                .set(WebhookDelivery::getHttpStatus, httpStatus)
                .set(WebhookDelivery::getDurationMs, durationMs)
                .set(WebhookDelivery::getResponseSnippet, snippet)
                .set(WebhookDelivery::getLastError, error)
                .set(WebhookDelivery::getNextRetryAt, nextRetry.orElse(null))
                .set(WebhookDelivery::getUpdatedAt, executeTime)
                .eq(WebhookDelivery::getId, delivery.getId()));
        recordFailureAndCheckCircuitBreaker(endpoint, httpStatus, executeTime, windowExpired);
    }

    private void recordFailureAndCheckCircuitBreaker(WebhookEndpoint endpoint, Integer httpStatus,
                                                     LocalDateTime executeTime, boolean forceTrip) {
        LocalDateTime firstFailure = endpoint.getFirstFailureAt() != null ? endpoint.getFirstFailureAt() : executeTime;
        boolean exceededSevenDays = executeTime.isAfter(firstFailure.plusDays(properties.getMaxRetryDays()));
        boolean trip = forceTrip || exceededSevenDays;

        LambdaUpdateWrapper<WebhookEndpoint> update = new LambdaUpdateWrapper<WebhookEndpoint>()
                .set(WebhookEndpoint::getConsecutiveFailures, endpoint.getConsecutiveFailures() + 1)
                .set(WebhookEndpoint::getFirstFailureAt, firstFailure)
                .set(WebhookEndpoint::getLastDeliveredAt, executeTime)
                .set(WebhookEndpoint::getLastStatusCode, httpStatus)
                .set(WebhookEndpoint::getUpdatedAt, executeTime)
                .eq(WebhookEndpoint::getId, endpoint.getId());
        if (trip) {
            update.set(WebhookEndpoint::getStatus, WebhookEndpointStatus.CIRCUIT_OPEN);
        }
        endpointMapper.update(null, update);

        if (trip) {
            endpointCache.evict(endpoint.getOrgId());
            log.warn("Webhook 端点连续失败超过 {} 天或触发永久安全拦截，已自动熔断 orgId={} endpointId={}",
                    properties.getMaxRetryDays(), endpoint.getOrgId(), endpoint.getId());
        }
    }

    private void markSkipped(Long deliveryId, LocalDateTime executeTime, String reason) {
        deliveryMapper.update(null, new LambdaUpdateWrapper<WebhookDelivery>()
                .set(WebhookDelivery::getStatus, WebhookDeliveryStatus.SKIPPED)
                .set(WebhookDelivery::getLastError, truncate(reason))
                .set(WebhookDelivery::getNextRetryAt, null)
                .set(WebhookDelivery::getUpdatedAt, executeTime)
                .eq(WebhookDelivery::getId, deliveryId));
    }

    private void markFailed(Long deliveryId, int attemptCount, Integer httpStatus, Integer durationMs,
                            String snippet, String error, LocalDateTime executeTime) {
        deliveryMapper.update(null, new LambdaUpdateWrapper<WebhookDelivery>()
                .set(WebhookDelivery::getStatus, WebhookDeliveryStatus.FAILED)
                .set(WebhookDelivery::getAttemptCount, attemptCount)
                .set(WebhookDelivery::getHttpStatus, httpStatus)
                .set(WebhookDelivery::getDurationMs, durationMs)
                .set(WebhookDelivery::getResponseSnippet, snippet)
                .set(WebhookDelivery::getLastError, truncate(error))
                .set(WebhookDelivery::getNextRetryAt, null)
                .set(WebhookDelivery::getUpdatedAt, executeTime)
                .eq(WebhookDelivery::getId, deliveryId));
    }

    String buildEnvelopeJson(DomainEvent event) {
        Map<String, Object> data = parseJsonMap(event.getPayload());
        signProjectCoverIfPresent(data);

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", "evt_" + event.getId());
        envelope.put("eventType", event.getEventType());
        envelope.put("occurredAt", TIME_FORMATTER.format(event.getOccurredAt()));
        envelope.put("orgId", Long.toString(event.getOrgId()));
        if (event.getActorId() != null) {
            Map<String, Object> actor = new LinkedHashMap<>();
            actor.put("userId", Long.toString(event.getActorId()));
            actor.put("nickname", event.getActorNickname());
            envelope.put("actor", actor);
        } else {
            envelope.put("actor", null);
        }
        envelope.put("data", data);

        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Webhook 事件信封序列化失败", exception);
        }
    }

    @SuppressWarnings("unchecked")
    private void signProjectCoverIfPresent(Map<String, Object> data) {
        Object projectObj = data.get("project");
        if (projectObj instanceof Map<?, ?> rawProject) {
            Map<String, Object> projectMap = (Map<String, Object>) rawProject;
            applyCoverSignature(projectMap);
            return;
        }
        if (data.containsKey("coverFileId")) {
            applyCoverSignature(data);
        }
    }

    private void applyCoverSignature(Map<String, Object> target) {
        Object rawCoverFileId = target.remove("coverFileId");
        Long coverFileId = parseLong(rawCoverFileId);
        Optional<ResourceReadUrlExpiryBO> signed = coverFileId != null
                ? resourceService.signReadUrlWithTtl(coverFileId, COVER_URL_TTL_SECONDS)
                : Optional.empty();
        if (signed.isPresent()) {
            target.put("coverUrl", signed.get().readUrl());
            target.put("coverUrlExpireAt", TIME_FORMATTER.format(signed.get().expireAt()));
        } else {
            target.put("coverUrl", null);
            target.put("coverUrlExpireAt", null);
        }
    }

    private static Long parseLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String str && !str.isBlank()) {
            try {
                return Long.parseLong(str);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private OrgWebhookOutboxPayload parseOutboxPayload(OutboxMessage message) {
        try {
            return objectMapper.readValue(message.getPayload(), OrgWebhookOutboxPayload.class);
        } catch (JsonProcessingException exception) {
            throw new OutboxPermanentException("Webhook outbox payload 解析失败");
        }
    }

    private Map<String, Object> parseJsonMap(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return new LinkedHashMap<>(objectMapper.readValue(json, MAP_TYPE));
        } catch (JsonProcessingException exception) {
            throw new OutboxPermanentException("领域事件 payload 解析失败");
        }
    }

    private static String truncate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= ERROR_LIMIT ? text : text.substring(0, ERROR_LIMIT);
    }
}
