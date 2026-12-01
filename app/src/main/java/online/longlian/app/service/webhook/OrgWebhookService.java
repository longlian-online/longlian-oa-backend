package online.longlian.app.service.webhook;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.properties.WebhookProperties;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.lock.LockService;
import online.longlian.app.infra.outbox.OutboxService;
import online.longlian.app.infra.webhook.WebhookDeliveryClient;
import online.longlian.app.infra.webhook.WebhookEventCatalog;
import online.longlian.app.infra.webhook.WebhookHttpResult;
import online.longlian.app.infra.webhook.WebhookSecretEncryptor;
import online.longlian.app.infra.webhook.WebhookUrlValidator;
import online.longlian.app.mapper.DomainEventMapper;
import online.longlian.app.mapper.OutboxMessageMapper;
import online.longlian.app.mapper.WebhookDeliveryMapper;
import online.longlian.app.mapper.WebhookEndpointEventMapper;
import online.longlian.app.mapper.WebhookEndpointMapper;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.webhook.WebhookCreateParamsBO;
import online.longlian.app.pojo.bo.webhook.WebhookDeliveryListParamsBO;
import online.longlian.app.pojo.bo.webhook.WebhookDeliveryResultBO;
import online.longlian.app.pojo.bo.webhook.WebhookEndpointResultBO;
import online.longlian.app.pojo.bo.webhook.WebhookSecretResultBO;
import online.longlian.app.pojo.bo.webhook.WebhookTestResultBO;
import online.longlian.app.pojo.bo.webhook.WebhookUpdateParamsBO;
import online.longlian.app.pojo.entity.DomainEvent;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.pojo.entity.WebhookDelivery;
import online.longlian.app.pojo.entity.WebhookEndpoint;
import online.longlian.app.pojo.entity.WebhookEndpointEvent;
import online.longlian.common.enumeration.OutboxMessageStatus;
import online.longlian.common.enumeration.OutboxMessageType;
import online.longlian.common.enumeration.WebhookDeliveryStatus;
import online.longlian.common.enumeration.WebhookEndpointStatus;
import online.longlian.common.service.DistributedLockService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 组织级 Webhook 核心领域服务：端点配置维护、连通性测试、投递日志查询与手动重放。
 */
@Service
@RequiredArgsConstructor
public class OrgWebhookService {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final WebhookEndpointMapper endpointMapper;
    private final WebhookEndpointEventMapper endpointEventMapper;
    private final WebhookDeliveryMapper deliveryMapper;
    private final DomainEventMapper domainEventMapper;
    private final OutboxMessageMapper outboxMessageMapper;
    private final OutboxService outboxService;
    private final WebhookEndpointCache endpointCache;
    private final WebhookSecretEncryptor secretEncryptor;
    private final WebhookDeliveryClient deliveryClient;
    private final WebhookEnvelopeBuilder envelopeBuilder;
    private final LockService lockService;
    private final WebhookProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public List<WebhookEndpointResultBO> listEndpoints(Long orgId) {
        List<WebhookEndpoint> endpoints = endpointMapper.selectList(
                new LambdaQueryWrapper<WebhookEndpoint>()
                        .eq(WebhookEndpoint::getOrgId, orgId)
                        .orderByDesc(WebhookEndpoint::getId));
        if (endpoints.isEmpty()) {
            return List.of();
        }
        List<Long> endpointIds = endpoints.stream().map(WebhookEndpoint::getId).toList();
        Map<Long, List<String>> eventsByEndpoint = endpointEventMapper.selectList(
                        new LambdaQueryWrapper<WebhookEndpointEvent>()
                                .eq(WebhookEndpointEvent::getOrgId, orgId)
                                .in(WebhookEndpointEvent::getEndpointId, endpointIds)
                                .orderByAsc(WebhookEndpointEvent::getId))
                .stream()
                .collect(Collectors.groupingBy(
                        WebhookEndpointEvent::getEndpointId,
                        Collectors.mapping(WebhookEndpointEvent::getEventType, Collectors.toList())));

        return endpoints.stream().map(e -> WebhookEndpointResultBO.builder()
                .id(e.getId())
                .name(e.getName())
                .url(e.getUrl())
                .allowHttp(Boolean.TRUE.equals(e.getAllowHttp()))
                .events(eventsByEndpoint.getOrDefault(e.getId(), List.of()))
                .status(e.getStatus())
                .consecutiveFailures(e.getConsecutiveFailures())
                .firstFailureAt(e.getFirstFailureAt())
                .lastDeliveredAt(e.getLastDeliveredAt())
                .lastStatusCode(e.getLastStatusCode())
                .createdAt(e.getCreatedAt())
                .updatedAt(e.getUpdatedAt())
                .build()).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public WebhookSecretResultBO createEndpoint(WebhookCreateParamsBO params) {
        boolean allowHttp = Boolean.TRUE.equals(params.allowHttp());
        String normalizedUrl = validateUrl(params.url(), allowHttp);
        List<String> normalizedEvents = normalizeAndValidateEvents(params.events());

        String secretPlaintext = secretEncryptor.generateSecret();
        String secretEncrypted = secretEncryptor.encrypt(secretPlaintext);
        LocalDateTime now = LocalDateTime.now(clock);
        Long endpointId = IdWorker.getId();

        try (DistributedLockService.Lock ignored = lockService.tryAcquireOrThrow(
                "webhook:create:" + params.orgId(), 5, TimeUnit.SECONDS)) {
            long count = endpointMapper.selectCount(new LambdaQueryWrapper<WebhookEndpoint>()
                    .eq(WebhookEndpoint::getOrgId, params.orgId()));
            if (count >= properties.getMaxEndpointsPerOrg()) {
                throw new AppException(ResultCode.OPERATION_FAIL,
                        "每个组织最多配置 " + properties.getMaxEndpointsPerOrg() + " 个 Webhook 端点");
            }
            WebhookEndpoint endpoint = WebhookEndpoint.builder()
                    .id(endpointId)
                    .orgId(params.orgId())
                    .name(params.name().trim())
                    .url(normalizedUrl)
                    .allowHttp(allowHttp)
                    .secretEncrypted(secretEncrypted)
                    .status(WebhookEndpointStatus.ENABLED)
                    .consecutiveFailures(0)
                    .creatorId(params.creatorId())
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
            endpointMapper.insert(endpoint);
            insertEndpointEvents(params.orgId(), endpointId, normalizedEvents, now);
        }

        evictCacheAfterCommit(params.orgId());
        return new WebhookSecretResultBO(endpointId, secretPlaintext);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateEndpoint(WebhookUpdateParamsBO params) {
        WebhookEndpoint endpoint = requireOrgEndpoint(params.orgId(), params.endpointId());
        boolean allowHttp = params.allowHttp() != null
                ? params.allowHttp()
                : Boolean.TRUE.equals(endpoint.getAllowHttp());
        String normalizedUrl = validateUrl(params.url(), allowHttp);
        List<String> normalizedEvents = normalizeAndValidateEvents(params.events());
        LocalDateTime now = LocalDateTime.now(clock);

        WebhookEndpointStatus nextStatus = endpoint.getStatus();
        boolean resetFailures = false;
        if (params.enabled() != null) {
            if (params.enabled()) {
                nextStatus = WebhookEndpointStatus.ENABLED;
                resetFailures = endpoint.getStatus() == WebhookEndpointStatus.CIRCUIT_OPEN;
            } else {
                nextStatus = WebhookEndpointStatus.DISABLED;
            }
        }

        LambdaUpdateWrapper<WebhookEndpoint> update = new LambdaUpdateWrapper<WebhookEndpoint>()
                .set(WebhookEndpoint::getName, params.name().trim())
                .set(WebhookEndpoint::getUrl, normalizedUrl)
                .set(WebhookEndpoint::getAllowHttp, allowHttp)
                .set(WebhookEndpoint::getStatus, nextStatus)
                .set(WebhookEndpoint::getUpdatedAt, now)
                .eq(WebhookEndpoint::getId, params.endpointId())
                .eq(WebhookEndpoint::getOrgId, params.orgId());
        if (resetFailures) {
            update.set(WebhookEndpoint::getConsecutiveFailures, 0)
                    .set(WebhookEndpoint::getFirstFailureAt, null);
        }
        endpointMapper.update(null, update);

        endpointEventMapper.delete(new LambdaQueryWrapper<WebhookEndpointEvent>()
                .eq(WebhookEndpointEvent::getOrgId, params.orgId())
                .eq(WebhookEndpointEvent::getEndpointId, params.endpointId()));
        insertEndpointEvents(params.orgId(), params.endpointId(), normalizedEvents, now);
        evictCacheAfterCommit(params.orgId());
    }

    @Transactional(rollbackFor = Exception.class)
    public WebhookSecretResultBO rotateSecret(Long orgId, Long endpointId) {
        requireOrgEndpoint(orgId, endpointId);
        String secretPlaintext = secretEncryptor.generateSecret();
        String secretEncrypted = secretEncryptor.encrypt(secretPlaintext);
        endpointMapper.update(null, new LambdaUpdateWrapper<WebhookEndpoint>()
                .set(WebhookEndpoint::getSecretEncrypted, secretEncrypted)
                .set(WebhookEndpoint::getUpdatedAt, LocalDateTime.now(clock))
                .eq(WebhookEndpoint::getId, endpointId)
                .eq(WebhookEndpoint::getOrgId, orgId));
        return new WebhookSecretResultBO(endpointId, secretPlaintext);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteEndpoint(Long orgId, Long endpointId) {
        requireOrgEndpoint(orgId, endpointId);
        endpointMapper.deleteById(endpointId);
        endpointEventMapper.delete(new LambdaQueryWrapper<WebhookEndpointEvent>()
                .eq(WebhookEndpointEvent::getOrgId, orgId)
                .eq(WebhookEndpointEvent::getEndpointId, endpointId));
        evictCacheAfterCommit(orgId);
    }

    public WebhookTestResultBO testPing(Long orgId, Long endpointId, Long actorUserId) {
        WebhookEndpoint endpoint = requireOrgEndpoint(orgId, endpointId);
        LocalDateTime now = LocalDateTime.now(clock);
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", "evt_ping_" + IdWorker.getId());
        envelope.put("eventType", WebhookEventCatalog.PING);
        envelope.put("occurredAt", TIME_FORMATTER.format(now));
        envelope.put("orgId", Long.toString(orgId));
        envelope.put("actor", Map.of("userId", Long.toString(actorUserId)));
        envelope.put("data", Map.of("message", "pong", "endpointId", Long.toString(endpointId)));

        String body;
        try {
            body = objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException exception) { // skipcq: TCV-001 Map<String, Object> 标量结构序列化不会失败
            throw new IllegalStateException("测试事件序列化失败", exception); // skipcq: TCV-001
        }

        try {
            WebhookHttpResult result = deliveryClient.send(
                    endpoint.getUrl(),
                    endpoint.getSecretEncrypted(),
                    WebhookEventCatalog.PING,
                    "ping_" + IdWorker.getId(),
                    body,
                    Boolean.TRUE.equals(endpoint.getAllowHttp()));
            return WebhookTestResultBO.builder()
                    .success(result.is2xx())
                    .httpStatus(result.statusCode())
                    .durationMs(result.durationMs())
                    .responseSnippet(result.responseSnippet())
                    .errorMessage(result.is2xx() ? null : "HTTP " + result.statusCode())
                    .build();
        } catch (IllegalArgumentException | SecurityException | IOException exception) {
            return WebhookTestResultBO.builder()
                    .success(false)
                    .errorMessage(exception.getMessage())
                    .build();
        }
    }

    public PageResultBO<WebhookDeliveryResultBO> listDeliveries(WebhookDeliveryListParamsBO params) {
        requireOrgEndpoint(params.orgId(), params.endpointId());
        Page<WebhookDelivery> page = new Page<>(params.page().getPageNum(), params.page().getPageSize());
        LambdaQueryWrapper<WebhookDelivery> query = new LambdaQueryWrapper<WebhookDelivery>()
                .eq(WebhookDelivery::getOrgId, params.orgId())
                .eq(WebhookDelivery::getEndpointId, params.endpointId())
                .eq(params.status() != null, WebhookDelivery::getStatus, params.status())
                .eq(StringUtils.hasText(params.eventType()), WebhookDelivery::getEventType, params.eventType())
                .orderByDesc(WebhookDelivery::getId);
        Page<WebhookDelivery> result = deliveryMapper.selectPage(page, query);
        List<WebhookDelivery> records = result.getRecords();
        if (records == null || records.isEmpty()) {
            return new PageResultBO<>(List.of(), result.getTotal());
        }
        List<Long> eventIds = records.stream().map(WebhookDelivery::getDomainEventId).distinct().toList();
        Map<Long, DomainEvent> eventMap = domainEventMapper.selectBatchIds(eventIds).stream()
                .collect(Collectors.toMap(DomainEvent::getId, e -> e));

        List<WebhookDeliveryResultBO> list = records.stream().map(d -> {
            DomainEvent event = eventMap.get(d.getDomainEventId());
            String envelopeJson = event != null ? envelopeBuilder.buildEnvelopeJson(event) : null;
            return WebhookDeliveryResultBO.builder()
                    .id(d.getId())
                    .endpointId(d.getEndpointId())
                    .eventId("evt_" + d.getDomainEventId())
                    .eventType(d.getEventType())
                    .status(d.getStatus())
                    .attemptCount(d.getAttemptCount())
                    .httpStatus(d.getHttpStatus())
                    .durationMs(d.getDurationMs())
                    .responseSnippet(d.getResponseSnippet())
                    .lastError(d.getLastError())
                    .nextRetryAt(d.getNextRetryAt())
                    .deliveredAt(d.getDeliveredAt())
                    .createdAt(d.getCreatedAt())
                    .payload(envelopeJson)
                    .build();
        }).toList();
        return new PageResultBO<>(list, result.getTotal());
    }

    @Transactional(rollbackFor = Exception.class)
    public void replayDelivery(Long orgId, Long deliveryId) {
        WebhookDelivery delivery = deliveryMapper.selectById(deliveryId);
        if (delivery == null || !orgId.equals(delivery.getOrgId())) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "投递记录不存在");
        }
        if (delivery.getStatus() != WebhookDeliveryStatus.FAILED
                && delivery.getStatus() != WebhookDeliveryStatus.SKIPPED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "仅失败或已跳过的投递记录支持重放");
        }
        WebhookEndpoint endpoint = requireOrgEndpoint(orgId, delivery.getEndpointId());
        if (endpoint.getStatus() != WebhookEndpointStatus.ENABLED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "端点未启用，请先启用后再重放");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        deliveryMapper.update(null, new LambdaUpdateWrapper<WebhookDelivery>()
                .set(WebhookDelivery::getStatus, WebhookDeliveryStatus.PENDING)
                .set(WebhookDelivery::getLastError, null)
                .set(WebhookDelivery::getNextRetryAt, now)
                .set(WebhookDelivery::getUpdatedAt, now)
                .eq(WebhookDelivery::getId, deliveryId));

        String dedupeKey = Long.toString(deliveryId);
        OutboxMessage existing = outboxMessageMapper.selectOne(new LambdaQueryWrapper<OutboxMessage>()
                .eq(OutboxMessage::getType, OutboxMessageType.ORG_WEBHOOK)
                .eq(OutboxMessage::getDedupeKey, dedupeKey));
        if (existing != null) {
            outboxMessageMapper.update(null, new LambdaUpdateWrapper<OutboxMessage>()
                    .set(OutboxMessage::getStatus, OutboxMessageStatus.PENDING)
                    .set(OutboxMessage::getAttemptCount, 0)
                    .set(OutboxMessage::getAvailableAt, now)
                    .set(OutboxMessage::getLockedUntil, null)
                    .set(OutboxMessage::getLastError, null)
                    .set(OutboxMessage::getCreatedAt, now)
                    .set(OutboxMessage::getUpdatedAt, now)
                    .eq(OutboxMessage::getId, existing.getId()));
        } else {
            String payloadJson;
            try {
                payloadJson = objectMapper.writeValueAsString(Map.of("deliveryId", deliveryId, "orgId", orgId));
            } catch (JsonProcessingException exception) { // skipcq: TCV-001 Map<String, Object> 标量结构序列化不会失败
                throw new IllegalStateException("Webhook outbox payload 序列化失败", exception); // skipcq: TCV-001
            }
            outboxService.enqueueAll(List.of(OutboxMessage.builder()
                    .type(OutboxMessageType.ORG_WEBHOOK)
                    .dedupeKey(dedupeKey)
                    .payload(payloadJson)
                    .status(OutboxMessageStatus.PENDING)
                    .attemptCount(0)
                    .availableAt(now)
                    .createdAt(now)
                    .updatedAt(now)
                    .build()));
        }
    }

    private WebhookEndpoint requireOrgEndpoint(Long orgId, Long endpointId) {
        WebhookEndpoint endpoint = endpointMapper.selectById(endpointId);
        if (endpoint == null || !orgId.equals(endpoint.getOrgId())) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "Webhook 端点不存在");
        }
        return endpoint;
    }

    private static String validateUrl(String url, boolean allowHttp) {
        try {
            return WebhookUrlValidator.validateConfiguredUrl(url, allowHttp).toString();
        } catch (IllegalArgumentException exception) {
            throw new AppException(ResultCode.PARAM_ERROR, exception.getMessage());
        }
    }

    private static List<String> normalizeAndValidateEvents(List<String> events) {
        List<String> distinct = events.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .toList();
        if (distinct.isEmpty()) {
            throw new AppException(ResultCode.PARAM_ERROR, "请至少选择一个订阅事件");
        }
        for (String eventType : distinct) {
            if (!WebhookEventCatalog.isSubscribable(eventType)) {
                throw new AppException(ResultCode.PARAM_ERROR, "不支持的订阅事件类型: " + eventType);
            }
        }
        return distinct;
    }

    private void insertEndpointEvents(Long orgId, Long endpointId, List<String> events, LocalDateTime now) {
        for (String eventType : events) {
            endpointEventMapper.insert(WebhookEndpointEvent.builder()
                    .id(IdWorker.getId())
                    .orgId(orgId)
                    .endpointId(endpointId)
                    .eventType(eventType)
                    .createdAt(now)
                    .build());
        }
    }

    private void evictCacheAfterCommit(Long orgId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                endpointCache.evict(orgId);
            }
        });
    }
}
