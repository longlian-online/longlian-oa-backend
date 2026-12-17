package online.longlian.app.usecase.webhook;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import online.longlian.app.common.properties.WebhookProperties;
import online.longlian.app.infra.outbox.OutboxPermanentException;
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
import online.longlian.app.service.webhook.WebhookEndpointCache;
import online.longlian.app.service.webhook.WebhookEnvelopeBuilder;
import online.longlian.common.enumeration.WebhookEndpointStatus;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrgWebhookOutboxHandlerTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 30, 22, 0);

    private WebhookDeliveryMapper deliveryMapper;
    private WebhookEndpointMapper endpointMapper;
    private DomainEventMapper domainEventMapper;
    private WebhookEndpointCache endpointCache;
    private ResourceService resourceService;
    private WebhookDeliveryClient deliveryClient;
    private OrgWebhookOutboxHandler handler;

    @BeforeAll
    static void initTables() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), WebhookDelivery.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), WebhookEndpoint.class);
    }

    @BeforeEach
    void setUp() {
        deliveryMapper = mock(WebhookDeliveryMapper.class);
        endpointMapper = mock(WebhookEndpointMapper.class);
        domainEventMapper = mock(DomainEventMapper.class);
        endpointCache = mock(WebhookEndpointCache.class);
        resourceService = mock(ResourceService.class);
        deliveryClient = mock(WebhookDeliveryClient.class);
        ObjectMapper mapper = JsonMapper.builder().build();
        handler = new OrgWebhookOutboxHandler(
                deliveryMapper, endpointMapper, domainEventMapper, endpointCache,
                new WebhookEnvelopeBuilder(resourceService, mapper), deliveryClient,
                new WebhookProperties(), mapper);
    }

    @Test
    void shouldSignSevenDayCoverUrlAndDeliverSuccessfully() throws Exception {
        WebhookDelivery delivery = WebhookDelivery.builder()
                .id(100L).orgId(1L).endpointId(10L).domainEventId(200L).attemptCount(0).build();
        WebhookEndpoint endpoint = WebhookEndpoint.builder()
                .id(10L).orgId(1L).url("https://bot.example.com/hook").secretEncrypted("enc")
                .status(WebhookEndpointStatus.ENABLED).consecutiveFailures(3).firstFailureAt(NOW.minusHours(1)).build();
        DomainEvent event = DomainEvent.builder()
                .id(200L).orgId(1L).eventType("task.submitted").actorId(5L).actorNickname("小王")
                .payload("{\"project\":{\"id\":\"30\",\"title\":\"企划\",\"coverFileId\":\"999\"}}")
                .occurredAt(NOW).build();

        when(deliveryMapper.selectById(100L)).thenReturn(delivery);
        when(endpointMapper.selectById(10L)).thenReturn(endpoint);
        when(domainEventMapper.selectById(200L)).thenReturn(event);
        when(resourceService.signReadUrlWithTtl(999L, 7 * 86400L)).thenReturn(
                Optional.of(new ResourceReadUrlExpiryBO("https://cos.example.com/cover.png", NOW.plusDays(7))));
        when(deliveryClient.send(eq("https://bot.example.com/hook"), eq("enc"), eq("task.submitted"), eq("100"), anyString(), eq(false)))
                .thenReturn(new WebhookHttpResult(200, 42, "ok"));

        OutboxMessage msg = OutboxMessage.builder()
                .id(1L).payload("{\"deliveryId\":100,\"orgId\":1}").createdAt(NOW).attemptCount(1).build();
        handler.deliver(msg, NOW);

        verify(deliveryClient).send(anyString(), anyString(), eq("task.submitted"), eq("100"),
                org.mockito.ArgumentMatchers.argThat(body ->
                        body.contains("https://cos.example.com/cover.png") && body.contains("coverUrlExpireAt") && !body.contains("coverFileId")),
                eq(false));
    }

    @Test
    void shouldSkipWhenEndpointDisabled() {
        WebhookDelivery delivery = WebhookDelivery.builder()
                .id(100L).orgId(1L).endpointId(10L).domainEventId(200L).attemptCount(0).build();
        WebhookEndpoint endpoint = WebhookEndpoint.builder()
                .id(10L).orgId(1L).status(WebhookEndpointStatus.DISABLED).build();

        when(deliveryMapper.selectById(100L)).thenReturn(delivery);
        when(endpointMapper.selectById(10L)).thenReturn(endpoint);

        OutboxMessage msg = OutboxMessage.builder().id(1L).payload("{\"deliveryId\":100,\"orgId\":1}").build();
        assertThatThrownBy(() -> handler.deliver(msg, NOW)).isInstanceOf(OutboxSkipException.class);
    }

    @Test
    void shouldTripCircuitBreakerAfterSevenDaysOfContinuousFailure() throws Exception {
        WebhookDelivery delivery = WebhookDelivery.builder()
                .id(100L).orgId(1L).endpointId(10L).domainEventId(200L).attemptCount(20).build();
        WebhookEndpoint endpoint = WebhookEndpoint.builder()
                .id(10L).orgId(1L).url("https://bot.example.com/hook").secretEncrypted("enc")
                .status(WebhookEndpointStatus.ENABLED).consecutiveFailures(20)
                .firstFailureAt(NOW.minusDays(7).minusMinutes(1)).build();
        DomainEvent event = DomainEvent.builder()
                .id(200L).orgId(1L).eventType("project.created").payload("{\"projectId\":\"30\"}").occurredAt(NOW).build();

        when(deliveryMapper.selectById(100L)).thenReturn(delivery);
        when(endpointMapper.selectById(10L)).thenReturn(endpoint);
        when(domainEventMapper.selectById(200L)).thenReturn(event);
        when(deliveryClient.send(anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean()))
                .thenReturn(new WebhookHttpResult(503, 100, "unavailable"));

        OutboxMessage msg = OutboxMessage.builder()
                .id(1L).payload("{\"deliveryId\":100,\"orgId\":1}")
                .createdAt(NOW.minusDays(7).minusMinutes(1)).attemptCount(21).build();

        assertThatThrownBy(() -> handler.deliver(msg, NOW)).isInstanceOf(IllegalStateException.class);
        verify(endpointCache).evict(1L);
    }

    @Test
    void shouldThrowPermanentExceptionOn4xx() throws Exception {
        WebhookDelivery delivery = WebhookDelivery.builder()
                .id(100L).orgId(1L).endpointId(10L).domainEventId(200L).attemptCount(0).build();
        WebhookEndpoint endpoint = WebhookEndpoint.builder()
                .id(10L).orgId(1L).url("https://bot.example.com/hook").secretEncrypted("enc")
                .status(WebhookEndpointStatus.ENABLED).consecutiveFailures(0).build();
        DomainEvent event = DomainEvent.builder()
                .id(200L).orgId(1L).eventType("project.created").payload("{}").occurredAt(NOW).build();

        when(deliveryMapper.selectById(100L)).thenReturn(delivery);
        when(endpointMapper.selectById(10L)).thenReturn(endpoint);
        when(domainEventMapper.selectById(200L)).thenReturn(event);
        when(deliveryClient.send(anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean()))
                .thenReturn(new WebhookHttpResult(404, 15, "not found"));

        OutboxMessage msg = OutboxMessage.builder()
                .id(1L).payload("{\"deliveryId\":100,\"orgId\":1}").createdAt(NOW).attemptCount(1).build();

        assertThatThrownBy(() -> handler.deliver(msg, NOW)).isInstanceOf(OutboxPermanentException.class);
    }
}
