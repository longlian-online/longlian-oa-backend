package online.longlian.app.service.webhook;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.properties.WebhookProperties;
import online.longlian.app.controller.orgadmin.OrgWebhookController;
import online.longlian.app.infra.event.DomainEvent;
import online.longlian.app.infra.lock.LockService;
import online.longlian.app.infra.outbox.OutboxPermanentException;
import online.longlian.app.infra.outbox.OutboxService;
import online.longlian.app.infra.outbox.OutboxSkipException;
import online.longlian.app.infra.webhook.WebhookDeliveryClient;
import online.longlian.app.infra.webhook.WebhookHttpResult;
import online.longlian.app.infra.webhook.WebhookSecretEncryptor;
import online.longlian.app.mapper.DomainEventMapper;
import online.longlian.app.mapper.OutboxMessageMapper;
import online.longlian.app.mapper.WebhookDeliveryMapper;
import online.longlian.app.mapper.WebhookEndpointEventMapper;
import online.longlian.app.mapper.WebhookEndpointMapper;
import online.longlian.app.pojo.bo.webhook.WebhookCreateParamsBO;
import online.longlian.app.pojo.bo.webhook.WebhookTestResultBO;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.pojo.entity.WebhookDelivery;
import online.longlian.app.pojo.entity.WebhookEndpoint;
import online.longlian.app.scheduled.task.WebhookCleanupTask;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.usecase.webhook.OrgWebhookEventSubscriber;
import online.longlian.app.usecase.webhook.OrgWebhookOutboxHandler;
import online.longlian.common.enumeration.WebhookDeliveryStatus;
import online.longlian.common.enumeration.WebhookEndpointStatus;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrgWebhookServiceTest {

    @BeforeAll
    static void initMybatisLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, WebhookDelivery.class);
        TableInfoHelper.initTableInfo(assistant, OutboxMessage.class);
        TableInfoHelper.initTableInfo(assistant, online.longlian.app.pojo.entity.DomainEvent.class);
        TableInfoHelper.initTableInfo(assistant, WebhookEndpoint.class);
    }

    @Test
    void shouldTestPingFor2xxNon2xxAndIoException() throws Exception {
        WebhookEndpointMapper endpointMapper = mock(WebhookEndpointMapper.class);
        WebhookDeliveryClient deliveryClient = mock(WebhookDeliveryClient.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

        OrgWebhookService service = new OrgWebhookService(
                endpointMapper,
                mock(WebhookEndpointEventMapper.class),
                mock(WebhookDeliveryMapper.class),
                mock(DomainEventMapper.class),
                mock(OutboxMessageMapper.class),
                mock(OutboxService.class),
                mock(WebhookEndpointCache.class),
                mock(WebhookSecretEncryptor.class),
                deliveryClient,
                mock(WebhookEnvelopeBuilder.class),
                mock(LockService.class),
                new WebhookProperties(),
                JsonMapper.builder().build(),
                clock);

        WebhookEndpoint endpoint = WebhookEndpoint.builder()
                .id(10L)
                .orgId(1L)
                .url("https://hooks.example.com/test")
                .secretEncrypted("cipher")
                .status(WebhookEndpointStatus.ENABLED)
                .build();
        when(endpointMapper.selectById(10L)).thenReturn(endpoint);

        when(deliveryClient.send(eq("https://hooks.example.com/test"), eq("cipher"), eq("webhook.ping"), anyString(), anyString(), eq(false)))
                .thenReturn(new WebhookHttpResult(200, 15, "ok"));
        WebhookTestResultBO ok = service.testPing(1L, 10L, 99L);
        assertThat(ok.success()).isTrue();
        assertThat(ok.httpStatus()).isEqualTo(200);
        assertThat(ok.errorMessage()).isNull();

        when(deliveryClient.send(anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean()))
                .thenReturn(new WebhookHttpResult(503, 25, "bad gateway"));
        WebhookTestResultBO failHttp = service.testPing(1L, 10L, 99L);
        assertThat(failHttp.success()).isFalse();
        assertThat(failHttp.errorMessage()).isEqualTo("HTTP 503");

        when(deliveryClient.send(anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean()))
                .thenThrow(new IOException("timeout"));
        WebhookTestResultBO failIo = service.testPing(1L, 10L, 99L);
        assertThat(failIo.success()).isFalse();
        assertThat(failIo.errorMessage()).isEqualTo("timeout");
    }

    @Test
    void shouldReplayDeliveryWhenOutboxRecordMissingAndRunCleanupTask() {
        WebhookEndpointMapper endpointMapper = mock(WebhookEndpointMapper.class);
        WebhookDeliveryMapper deliveryMapper = mock(WebhookDeliveryMapper.class);
        OutboxMessageMapper outboxMapper = mock(OutboxMessageMapper.class);
        OutboxService outboxService = mock(OutboxService.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

        OrgWebhookService service = new OrgWebhookService(
                endpointMapper,
                mock(WebhookEndpointEventMapper.class),
                deliveryMapper,
                mock(DomainEventMapper.class),
                outboxMapper,
                outboxService,
                mock(WebhookEndpointCache.class),
                mock(WebhookSecretEncryptor.class),
                mock(WebhookDeliveryClient.class),
                mock(WebhookEnvelopeBuilder.class),
                mock(LockService.class),
                new WebhookProperties(),
                JsonMapper.builder().build(),
                clock);

        when(deliveryMapper.selectById(500L)).thenReturn(WebhookDelivery.builder()
                .id(500L)
                .orgId(1L)
                .endpointId(10L)
                .status(WebhookDeliveryStatus.FAILED)
                .build());
        when(endpointMapper.selectById(10L)).thenReturn(WebhookEndpoint.builder()
                .id(10L)
                .orgId(1L)
                .status(WebhookEndpointStatus.ENABLED)
                .build());
        when(outboxMapper.selectOne(any())).thenReturn(null);

        service.replayDelivery(1L, 500L);
        verify(outboxService).enqueueAll(any());

        WebhookDeliveryMapper cleanupDeliveryMapper = mock(WebhookDeliveryMapper.class);
        DomainEventMapper cleanupEventMapper = mock(DomainEventMapper.class);
        WebhookCleanupTask task = new WebhookCleanupTask(cleanupDeliveryMapper, cleanupEventMapper, new WebhookProperties());
        task.execute(LocalDateTime.of(2026, 12, 1, 4, 30));
        verify(cleanupDeliveryMapper).delete(any());
        verify(cleanupEventMapper).delete(any());
    }

    @Test
    void shouldCoverControllerTestPingSubscriberNullOrgAndOutboxHandlerEdgeCases() throws Exception {
        OrgWebhookService mockService = mock(OrgWebhookService.class);
        when(mockService.testPing(1L, 10L, 99L)).thenReturn(WebhookTestResultBO.builder()
                .success(true).httpStatus(200).durationMs(12).responseSnippet("ok").build());
        OrgWebhookController controller = new OrgWebhookController(mockService);
        SessionContext session = mock(SessionContext.class);
        when(session.orgId()).thenReturn(1L);
        when(session.userId()).thenReturn(99L);
        var vo = controller.testPing(session, 10L);
        assertThat(vo.isSuccess()).isTrue();
        assertThat(vo.getHttpStatus()).isEqualTo(200);

        WebhookEndpointCache cache = mock(WebhookEndpointCache.class);
        OrgWebhookEventSubscriber subscriber = new OrgWebhookEventSubscriber(
                cache, mock(WebhookDeliveryMapper.class), mock(OutboxService.class),
                JsonMapper.builder().build(), Clock.systemUTC());
        subscriber.onEvent(DomainEvent.builder().eventType("project.created").build());
        verifyNoInteractions(cache);

        WebhookDeliveryMapper deliveryMapper = mock(WebhookDeliveryMapper.class);
        WebhookEndpointMapper endpointMapper = mock(WebhookEndpointMapper.class);
        DomainEventMapper eventMapper = mock(DomainEventMapper.class);
        WebhookEnvelopeBuilder envelopeBuilder = mock(WebhookEnvelopeBuilder.class);
        WebhookDeliveryClient deliveryClient = mock(WebhookDeliveryClient.class);
        OrgWebhookOutboxHandler handler = new OrgWebhookOutboxHandler(
                deliveryMapper,
                endpointMapper,
                eventMapper,
                mock(WebhookEndpointCache.class),
                envelopeBuilder,
                deliveryClient,
                new WebhookProperties(),
                JsonMapper.builder().build());

        assertThatThrownBy(() -> handler.deliver(OutboxMessage.builder().payload("{bad").build(), LocalDateTime.now()))
                .isInstanceOf(OutboxPermanentException.class);

        when(deliveryMapper.selectById(1L)).thenReturn(null);
        assertThatThrownBy(() -> handler.deliver(OutboxMessage.builder().payload("{\"deliveryId\":1,\"orgId\":1}").build(), LocalDateTime.now()))
                .isInstanceOf(OutboxSkipException.class);

        when(deliveryMapper.selectById(2L)).thenReturn(WebhookDelivery.builder()
                .id(2L).endpointId(10L).domainEventId(20L).attemptCount(0).build());
        when(endpointMapper.selectById(10L)).thenReturn(WebhookEndpoint.builder()
                .id(10L).orgId(1L).url("https://hooks.example.com/a").secretEncrypted("cipher")
                .consecutiveFailures(0)
                .status(WebhookEndpointStatus.ENABLED).build());
        when(eventMapper.selectById(20L)).thenReturn(null);
        assertThatThrownBy(() -> handler.deliver(OutboxMessage.builder().payload("{\"deliveryId\":2,\"orgId\":1}").build(), LocalDateTime.now()))
                .isInstanceOf(OutboxPermanentException.class);

        when(eventMapper.selectById(20L)).thenReturn(online.longlian.app.pojo.entity.DomainEvent.builder()
                .id(20L).orgId(1L).eventType("project.created").build());
        when(envelopeBuilder.buildEnvelopeJson(any())).thenReturn("{}");
        doThrow(new SecurityException((String) null))
                .when(deliveryClient).send(anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean());
        assertThatThrownBy(() -> handler.deliver(OutboxMessage.builder().payload("{\"deliveryId\":2,\"orgId\":1}").build(), LocalDateTime.now()))
                .isInstanceOf(OutboxPermanentException.class);

        doThrow(new IOException("conn reset"))
                .when(deliveryClient).send(anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean());
        assertThatThrownBy(() -> handler.deliver(
                OutboxMessage.builder().payload("{\"deliveryId\":2,\"orgId\":1}").attemptCount(1).createdAt(LocalDateTime.now()).build(),
                LocalDateTime.now()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRejectOverMaxEndpointsAndResetCircuitFailuresOnReEnable() {
        WebhookEndpointMapper endpointMapper = mock(WebhookEndpointMapper.class);
        WebhookEndpointEventMapper endpointEventMapper = mock(WebhookEndpointEventMapper.class);
        LockService lockService = mock(LockService.class);
        when(lockService.tryAcquireOrThrow(anyString(), any(long.class), any()))
                .thenReturn(null);
        WebhookProperties props = new WebhookProperties();
        props.setSecretKey("unit-test-master-key-123");
        props.setMaxEndpointsPerOrg(1);

        OrgWebhookService service = new OrgWebhookService(
                endpointMapper,
                endpointEventMapper,
                mock(WebhookDeliveryMapper.class),
                mock(DomainEventMapper.class),
                mock(OutboxMessageMapper.class),
                mock(OutboxService.class),
                mock(WebhookEndpointCache.class),
                new WebhookSecretEncryptor(props),
                mock(WebhookDeliveryClient.class),
                mock(WebhookEnvelopeBuilder.class),
                lockService,
                props,
                JsonMapper.builder().build(),
                Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC));

        when(endpointMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> service.createEndpoint(new WebhookCreateParamsBO(
                1L, 99L, "hook", "https://8.8.8.8/hook", false, List.of("project.created"))))
                .isInstanceOf(AppException.class);

        when(endpointMapper.selectById(10L)).thenReturn(WebhookEndpoint.builder()
                .id(10L).orgId(1L).status(WebhookEndpointStatus.CIRCUIT_OPEN).build());
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.updateEndpoint(new online.longlian.app.pojo.bo.webhook.WebhookUpdateParamsBO(
                    1L, 10L, "hook", "https://8.8.8.8/hook", false, List.of("project.created"), true));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        verify(endpointMapper).update(eq(null), any());
    }
}
