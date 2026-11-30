package online.longlian.app.usecase.webhook;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.infra.webhook.WebhookEventCatalog;
import online.longlian.app.mapper.WebhookEndpointEventMapper;
import online.longlian.app.mapper.WebhookEndpointMapper;
import online.longlian.app.pojo.entity.WebhookEndpoint;
import online.longlian.app.pojo.entity.WebhookEndpointEvent;
import online.longlian.common.enumeration.WebhookEndpointStatus;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 组织启用中 Webhook 订阅端点缓存（Redis 加速 + 故障降级直查 MariaDB）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebhookEndpointCache {

    private static final String KEY_PREFIX = "longlian:webhook:org-subs:";
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);
    private static final TypeReference<Map<String, List<Long>>> MAP_TYPE = new TypeReference<>() {
    };

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final WebhookEndpointMapper endpointMapper;
    private final WebhookEndpointEventMapper endpointEventMapper;

    public List<Long> findMatchingEnabledEndpointIds(Long orgId, String eventType) {
        Map<String, List<Long>> byEvent = loadByOrg(orgId);
        Set<Long> matched = new LinkedHashSet<>();
        List<Long> exact = byEvent.get(eventType);
        if (exact != null) {
            matched.addAll(exact);
        }
        List<Long> wildcard = byEvent.get(WebhookEventCatalog.WILDCARD);
        if (wildcard != null) {
            matched.addAll(wildcard);
        }
        return new ArrayList<>(matched);
    }

    public void evict(Long orgId) {
        if (orgId == null) {
            return;
        }
        try {
            redis.delete(KEY_PREFIX + orgId);
        } catch (RuntimeException exception) {
            log.warn("清理 Webhook 订阅缓存失败 orgId={}", orgId, exception);
        }
    }

    private Map<String, List<Long>> loadByOrg(Long orgId) {
        String key = KEY_PREFIX + orgId;
        try {
            String cached = redis.opsForValue().get(key);
            if (cached != null) {
                return objectMapper.readValue(cached, MAP_TYPE);
            }
        } catch (RuntimeException | JsonProcessingException exception) {
            log.warn("读取 Webhook 订阅缓存失败，降级直查数据库 orgId={}", orgId, exception);
        }

        Map<String, List<Long>> loaded = queryFromDb(orgId);
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(loaded), CACHE_TTL);
        } catch (RuntimeException | JsonProcessingException exception) {
            log.warn("回填 Webhook 订阅缓存失败 orgId={}", orgId, exception);
        }
        return loaded;
    }

    private Map<String, List<Long>> queryFromDb(Long orgId) {
        List<WebhookEndpoint> enabledEndpoints = endpointMapper.selectList(
                new LambdaQueryWrapper<WebhookEndpoint>()
                        .select(WebhookEndpoint::getId)
                        .eq(WebhookEndpoint::getOrgId, orgId)
                        .eq(WebhookEndpoint::getStatus, WebhookEndpointStatus.ENABLED));
        if (enabledEndpoints == null || enabledEndpoints.isEmpty()) {
            return Map.of();
        }
        Set<Long> enabledIds = enabledEndpoints.stream()
                .map(WebhookEndpoint::getId)
                .collect(Collectors.toSet());

        List<WebhookEndpointEvent> subscriptions = endpointEventMapper.selectList(
                new LambdaQueryWrapper<WebhookEndpointEvent>()
                        .select(WebhookEndpointEvent::getEndpointId, WebhookEndpointEvent::getEventType)
                        .eq(WebhookEndpointEvent::getOrgId, orgId)
                        .in(WebhookEndpointEvent::getEndpointId, enabledIds));

        Map<String, List<Long>> result = new HashMap<>();
        for (WebhookEndpointEvent sub : subscriptions) {
            result.computeIfAbsent(sub.getEventType(), k -> new ArrayList<>()).add(sub.getEndpointId());
        }
        return result;
    }
}
