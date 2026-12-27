package online.longlian.app.infra.storage;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.common.config.JacksonConfig;
import online.longlian.app.pojo.entity.Resource;
import online.longlian.common.enumeration.StorageType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ResourceReadMetadataCacheTest {

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOps;

    private ObjectMapper objectMapper;
    private ResourceReadMetadataCache cache;

    @BeforeEach
    void setUp() {
        objectMapper = JacksonConfig.createObjectMapper();
        cache = new ResourceReadMetadataCache(redis, objectMapper);
    }

    @Test
    void getAll_nullOrEmpty_returnsEmptyWithoutRedisCall() {
        assertThat(cache.getAll(null)).isEmpty();
        assertThat(cache.getAll(List.of())).isEmpty();
        verifyNoInteractions(redis);
    }

    @Test
    void getAll_readsValidEntriesAndSkipsMissesAndCorruptEntries() throws Exception {
        String validJson = objectMapper.writeValueAsString(new ResourceReadMetadataCache.CachedMetadata(
                1L, "avatar/1.png", StorageType.COS, 10L, "avatar", "a.png"));
        String mismatchedIdJson = objectMapper.writeValueAsString(new ResourceReadMetadataCache.CachedMetadata(
                99L, "avatar/99.png", StorageType.COS, 10L, "avatar", "x.png"));
        String missingKeyJson = "{\"id\":3,\"storageType\":\"COS\"}";
        String missingTypeJson = "{\"id\":4,\"storageKey\":\"avatar/4.png\"}";

        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.multiGet(List.of(
                ResourceReadMetadataCache.cacheKey(1L),
                ResourceReadMetadataCache.cacheKey(2L),
                ResourceReadMetadataCache.cacheKey(3L),
                ResourceReadMetadataCache.cacheKey(4L),
                ResourceReadMetadataCache.cacheKey(5L),
                ResourceReadMetadataCache.cacheKey(6L))))
                .thenReturn(Arrays.asList(validJson, null, missingKeyJson, missingTypeJson, mismatchedIdJson, "{broken"));

        Map<Long, Resource> hits = cache.getAll(List.of(1L, 2L, 3L, 4L, 5L, 6L));

        assertThat(hits).containsOnlyKeys(1L);
        Resource hit = hits.get(1L);
        assertThat(hit.getId()).isEqualTo(1L);
        assertThat(hit.getStorageKey()).isEqualTo("avatar/1.png");
        assertThat(hit.getStorageType()).isEqualTo(StorageType.COS);
        assertThat(hit.getOrgId()).isEqualTo(10L);
        assertThat(hit.getBizType()).isEqualTo("avatar");
        assertThat(hit.getFileName()).isEqualTo("a.png");
    }

    @Test
    void getAll_nullOrEmptyRedisResponse_returnsEmpty() {
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.multiGet(anyList())).thenReturn(null);
        assertThat(cache.getAll(List.of(1L))).isEmpty();

        when(valueOps.multiGet(anyList())).thenReturn(Collections.emptyList());
        assertThat(cache.getAll(List.of(1L))).isEmpty();
    }

    @Test
    void getAll_nullJsonPayload_treatedAsMiss() {
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.multiGet(anyList())).thenReturn(List.of("null"));

        assertThat(cache.getAll(List.of(1L))).isEmpty();
    }

    @Test
    void getAll_redisThrowsRuntimeException_fallsBackToEmpty() {
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.multiGet(anyList())).thenThrow(new RedisConnectionFailureException("redis down"));

        assertThat(cache.getAll(List.of(1L, 2L))).isEmpty();
    }

    @Test
    void putAll_writesValidResourcesAndSkipsIncompleteOnes() throws Exception {
        when(redis.opsForValue()).thenReturn(valueOps);
        Resource valid = Resource.builder()
                .id(1L).storageKey("cover/1.png").storageType(StorageType.LOCAL)
                .orgId(2L).bizType("cover").fileName("c.png").build();
        Resource noId = Resource.builder().storageKey("a").storageType(StorageType.COS).build();
        Resource noKey = Resource.builder().id(2L).storageType(StorageType.COS).build();
        Resource noType = Resource.builder().id(3L).storageKey("b").build();

        cache.putAll(null);
        cache.putAll(List.of());
        cache.putAll(Arrays.asList(null, noId, noKey, noType, valid));

        String expectedJson = objectMapper.writeValueAsString(new ResourceReadMetadataCache.CachedMetadata(
                1L, "cover/1.png", StorageType.LOCAL, 2L, "cover", "c.png"));
        verify(valueOps).set(ResourceReadMetadataCache.cacheKey(1L), expectedJson, Duration.ofDays(7));
        verify(valueOps, never()).set(eq(ResourceReadMetadataCache.cacheKey(2L)), anyString(), any());
        verify(valueOps, never()).set(eq(ResourceReadMetadataCache.cacheKey(3L)), anyString(), any());
    }

    @Test
    void putAll_swallowsRedisAndSerializationErrors() throws Exception {
        when(redis.opsForValue()).thenReturn(valueOps);
        doThrow(new RedisConnectionFailureException("redis write down"))
                .when(valueOps).set(anyString(), anyString(), any());
        Resource valid = Resource.builder()
                .id(1L).storageKey("cover/1.png").storageType(StorageType.COS).orgId(2L).build();

        assertThatCode(() -> cache.putAll(List.of(valid))).doesNotThrowAnyException();

        ObjectMapper failingMapper = mock(ObjectMapper.class);
        when(failingMapper.writeValueAsString(any()))
                .thenThrow(new JsonProcessingException("broken") {
                });
        ResourceReadMetadataCache failingCache = new ResourceReadMetadataCache(redis, failingMapper);
        assertThatCode(() -> failingCache.putAll(List.of(valid))).doesNotThrowAnyException();
    }

    @Test
    void evict_deletesKeyAndSwallowsRedisException() {
        cache.evict(null);
        verifyNoInteractions(redis);

        cache.evict(10L);
        verify(redis).delete(ResourceReadMetadataCache.cacheKey(10L));

        when(redis.delete(ResourceReadMetadataCache.cacheKey(11L)))
                .thenThrow(new RedisConnectionFailureException("redis down"));
        cache.evict(11L);
    }

    @Test
    void evictAll_batchDeletesDistinctNonNullKeysAndSwallowsRedisException() {
        cache.evictAll(null);
        cache.evictAll(List.of());
        cache.evictAll(Arrays.asList((Long) null));
        verifyNoInteractions(redis);

        cache.evictAll(Arrays.asList(1L, null, 2L, 1L));
        verify(redis).delete(List.of(
                ResourceReadMetadataCache.cacheKey(1L),
                ResourceReadMetadataCache.cacheKey(2L)));

        when(redis.delete(anyCollection())).thenThrow(new RedisConnectionFailureException("redis down"));
        cache.evictAll(List.of(3L));
    }
}
