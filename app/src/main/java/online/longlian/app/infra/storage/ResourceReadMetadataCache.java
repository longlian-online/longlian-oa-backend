package online.longlian.app.infra.storage;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.constants.RedisConstants;
import online.longlian.app.pojo.entity.Resource;
import online.longlian.common.enumeration.StorageType;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 已激活资源读取元数据缓存（Redis 加速 + 故障降级直查 MariaDB）。
 * 仅缓存已激活资源的不可变读取字段，不缓存未命中结果，弃置时同步失效。
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ResourceReadMetadataCache {

    static final Duration CACHE_TTL = Duration.ofMinutes(15);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    Map<Long, Resource> getAll(List<Long> resourceIds) {
        if (resourceIds == null || resourceIds.isEmpty()) {
            return Map.of();
        }
        List<String> keys = new ArrayList<>(resourceIds.size());
        for (Long id : resourceIds) {
            keys.add(cacheKey(id));
        }
        List<String> values;
        try {
            values = redis.opsForValue().multiGet(keys);
        } catch (RuntimeException exception) {
            log.warn("批量读取资源元数据缓存失败，降级直查数据库 count={}", resourceIds.size(), exception);
            return Map.of();
        }
        if (values == null || values.isEmpty()) {
            return Map.of();
        }
        Map<Long, Resource> hits = new HashMap<>();
        int limit = Math.min(resourceIds.size(), values.size());
        for (int i = 0; i < limit; i++) {
            String raw = values.get(i);
            if (raw == null) {
                continue;
            }
            Long id = resourceIds.get(i);
            Resource parsed = deserialize(id, raw);
            if (parsed != null) {
                hits.put(id, parsed);
            }
        }
        return hits;
    }

    void putAll(Collection<Resource> resources) {
        if (resources == null || resources.isEmpty()) {
            return;
        }
        for (Resource resource : resources) {
            if (resource == null || resource.getId() == null
                    || resource.getStorageKey() == null || resource.getStorageType() == null) {
                continue;
            }
            CachedMetadata payload = new CachedMetadata(
                    resource.getId(),
                    resource.getStorageKey(),
                    resource.getStorageType(),
                    resource.getOrgId(),
                    resource.getBizType(),
                    resource.getFileName());
            try {
                redis.opsForValue().set(cacheKey(resource.getId()), objectMapper.writeValueAsString(payload), CACHE_TTL);
            } catch (RuntimeException | JsonProcessingException exception) {
                log.warn("回填资源元数据缓存失败 resourceId={}", resource.getId(), exception);
            }
        }
    }

    void evict(Long resourceId) {
        if (resourceId == null) {
            return;
        }
        try {
            redis.delete(cacheKey(resourceId));
        } catch (RuntimeException exception) {
            log.warn("清理资源元数据缓存失败 resourceId={}", resourceId, exception);
        }
    }

    void evictAll(Collection<Long> resourceIds) {
        if (resourceIds == null || resourceIds.isEmpty()) {
            return;
        }
        List<String> keys = resourceIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .map(ResourceReadMetadataCache::cacheKey)
                .toList();
        if (keys.isEmpty()) {
            return;
        }
        try {
            redis.delete(keys);
        } catch (RuntimeException exception) {
            log.warn("批量清理资源元数据缓存失败 count={}", keys.size(), exception);
        }
    }

    private Resource deserialize(Long expectedId, String raw) {
        try {
            CachedMetadata metadata = objectMapper.readValue(raw, CachedMetadata.class);
            if (metadata == null || !expectedId.equals(metadata.id())
                    || metadata.storageKey() == null || metadata.storageType() == null) {
                log.warn("资源元数据缓存结构无效，降级直查数据库 resourceId={}", expectedId);
                return null;
            }
            return Resource.builder()
                    .id(metadata.id())
                    .storageKey(metadata.storageKey())
                    .storageType(metadata.storageType())
                    .orgId(metadata.orgId())
                    .bizType(metadata.bizType())
                    .fileName(metadata.fileName())
                    .build();
        } catch (JsonProcessingException | RuntimeException exception) {
            log.warn("反序列化资源元数据缓存失败，降级直查数据库 resourceId={}", expectedId, exception);
            return null;
        }
    }

    static String cacheKey(Long resourceId) {
        return RedisConstants.RESOURCE_READ_METADATA + resourceId;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CachedMetadata(
            Long id,
            String storageKey,
            StorageType storageType,
            Long orgId,
            String bizType,
            String fileName
    ) {
    }
}
