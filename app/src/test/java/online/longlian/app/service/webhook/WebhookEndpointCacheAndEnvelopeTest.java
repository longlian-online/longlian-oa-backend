package online.longlian.app.service.webhook;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import online.longlian.app.infra.outbox.OutboxPermanentException;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.WebhookEndpointEventMapper;
import online.longlian.app.mapper.WebhookEndpointMapper;
import online.longlian.app.pojo.bo.common.ResourceReadUrlExpiryBO;
import online.longlian.app.pojo.entity.DomainEvent;
import online.longlian.app.pojo.entity.WebhookEndpoint;
import online.longlian.app.pojo.entity.WebhookEndpointEvent;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WebhookEndpointCacheAndEnvelopeTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @BeforeAll
    static void initMybatisLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, WebhookEndpoint.class);
        TableInfoHelper.initTableInfo(assistant, WebhookEndpointEvent.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldLoadFromDbFallbackOnRedisErrorAndEvictCache() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(anyString())).thenThrow(new RuntimeException("redis down"));
        doThrow(new RuntimeException("redis write down")).when(valueOps).set(anyString(), anyString(), any(java.time.Duration.class));

        WebhookEndpointMapper endpointMapper = mock(WebhookEndpointMapper.class);
        WebhookEndpointEventMapper endpointEventMapper = mock(WebhookEndpointEventMapper.class);
        when(endpointMapper.selectList(any())).thenReturn(List.of(
                WebhookEndpoint.builder().id(101L).build(),
                WebhookEndpoint.builder().id(102L).build()
        ));
        when(endpointEventMapper.selectList(any())).thenReturn(List.of(
                WebhookEndpointEvent.builder().endpointId(101L).eventType("project.created").build(),
                WebhookEndpointEvent.builder().endpointId(102L).eventType("*").build()
        ));

        WebhookEndpointCache cache = new WebhookEndpointCache(redis, objectMapper, endpointMapper, endpointEventMapper);
        List<Long> matched = cache.findMatchingEnabledEndpointIds(10L, "project.created");
        assertThat(matched).containsExactlyInAnyOrder(101L, 102L);

        cache.evict(null);
        cache.evict(10L);
        verify(redis).delete("longlian:webhook:org-subs:10");

        when(redis.delete(anyString())).thenThrow(new RuntimeException("redis down"));
        cache.evict(10L);
    }

    @Test
    void shouldBuildEnvelopeAndSignProjectCoverUrl() throws Exception {
        ResourceService resourceService = mock(ResourceService.class);
        when(resourceService.signReadUrlWithTtl(55L, Duration.ofDays(7).toSeconds()))
                .thenReturn(Optional.of(new ResourceReadUrlExpiryBO(
                        "https://cdn.example.com/cover.png?sign=1",
                        LocalDateTime.of(2026, 12, 8, 12, 0, 0))));

        WebhookEnvelopeBuilder builder = new WebhookEnvelopeBuilder(resourceService, objectMapper);
        DomainEvent event = DomainEvent.builder()
                .id(9001L)
                .orgId(10L)
                .eventType("project.created")
                .actorId(20L)
                .actorNickname("alice")
                .occurredAt(LocalDateTime.of(2026, 12, 1, 12, 0, 0))
                .payload("{\"project\":{\"id\":\"1\",\"coverFileId\":\"55\"}}")
                .build();

        String json = builder.buildEnvelopeJson(event);
        JsonNode root = objectMapper.readTree(json);
        assertThat(root.path("eventId").asText()).isEqualTo("evt_9001");
        assertThat(root.path("actor").path("userId").asText()).isEqualTo("20");
        assertThat(root.path("data").path("project").path("coverUrl").asText())
                .isEqualTo("https://cdn.example.com/cover.png?sign=1");
        assertThat(root.path("data").path("project").path("coverUrlExpireAt").asText())
                .isEqualTo("2026-12-08 12:00:00");
        assertThat(root.path("data").path("project").has("coverFileId")).isFalse();

        DomainEvent noCoverEvent = DomainEvent.builder()
                .id(9002L)
                .orgId(10L)
                .eventType("project.deleted")
                .occurredAt(LocalDateTime.of(2026, 12, 1, 12, 0, 0))
                .payload("{\"coverFileId\":\"bad-id\"}")
                .build();
        JsonNode noCoverRoot = objectMapper.readTree(builder.buildEnvelopeJson(noCoverEvent));
        assertThat(noCoverRoot.path("actor").isNull()).isTrue();
        assertThat(noCoverRoot.path("data").path("coverUrl").isNull()).isTrue();

        DomainEvent badJsonEvent = DomainEvent.builder()
                .id(9003L)
                .orgId(10L)
                .eventType("project.created")
                .occurredAt(LocalDateTime.of(2026, 12, 1, 12, 0, 0))
                .payload("{broken")
                .build();
        assertThatThrownBy(() -> builder.buildEnvelopeJson(badJsonEvent))
                .isInstanceOf(OutboxPermanentException.class);
    }

    @Test
    void shouldSignTaskSubmittedFormAttachmentReadUrls() throws Exception {
        ResourceService resourceService = mock(ResourceService.class);
        when(resourceService.signReadUrlWithTtl(55L, Duration.ofDays(7).toSeconds()))
                .thenReturn(Optional.of(new ResourceReadUrlExpiryBO(
                        "https://cdn.example.com/cover.png?sign=1",
                        LocalDateTime.of(2026, 12, 8, 12, 0, 0))));
        when(resourceService.signReadUrlWithTtl(88L, Duration.ofDays(7).toSeconds()))
                .thenReturn(Optional.of(new ResourceReadUrlExpiryBO(
                        "https://cdn.example.com/script.docx?sign=2",
                        LocalDateTime.of(2026, 12, 8, 12, 30, 0))));

        WebhookEnvelopeBuilder builder = new WebhookEnvelopeBuilder(resourceService, objectMapper);
        DomainEvent event = DomainEvent.builder()
                .id(9010L)
                .orgId(10L)
                .eventType("task.submitted")
                .actorId(20L)
                .actorNickname("alice")
                .occurredAt(LocalDateTime.of(2026, 12, 1, 12, 30, 0))
                .payload("""
                        {
                          "project":{"id":"1","coverFileId":"55"},
                          "fields":[
                            {"key":"note","label":"备注","type":"text","value":"完成"},
                            {"key":"doc","label":"译文","type":"file","file":{"fileId":"88","fileName":"script.docx"}},
                            {"key":"opt","label":"补充","type":"file","file":null}
                          ]
                        }
                        """)
                .build();

        JsonNode root = objectMapper.readTree(builder.buildEnvelopeJson(event));
        JsonNode fields = root.path("data").path("fields");
        assertThat(fields).hasSize(3);
        assertThat(fields.get(0).path("value").asText()).isEqualTo("完成");
        assertThat(fields.get(1).path("file").path("fileId").asText()).isEqualTo("88");
        assertThat(fields.get(1).path("file").path("fileName").asText()).isEqualTo("script.docx");
        assertThat(fields.get(1).path("file").path("readUrl").asText())
                .isEqualTo("https://cdn.example.com/script.docx?sign=2");
        assertThat(fields.get(1).path("file").path("readUrlExpireAt").asText())
                .isEqualTo("2026-12-08 12:30:00");
        assertThat(fields.get(2).path("file").isNull()).isTrue();
    }
}
