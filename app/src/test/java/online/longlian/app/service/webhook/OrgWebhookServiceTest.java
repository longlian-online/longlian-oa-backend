package online.longlian.app.service.webhook;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.common.properties.WebhookProperties;
import online.longlian.app.infra.lock.LockService;
import online.longlian.app.infra.outbox.OutboxService;
import online.longlian.app.infra.webhook.WebhookDeliveryClient;
import online.longlian.app.infra.webhook.WebhookHttpResult;
import online.longlian.app.infra.webhook.WebhookSecretEncryptor;
import online.longlian.app.mapper.DomainEventMapper;
import online.longlian.app.mapper.OutboxMessageMapper;
import online.longlian.app.mapper.WebhookDeliveryMapper;
import online.longlian.app.mapper.WebhookEndpointEventMapper;
import online.longlian.app.mapper.WebhookEndpointMapper;
import online.longlian.app.pojo.bo.webhook.WebhookTestResultBO;
import online.longlian.app.pojo.entity.DomainEvent;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.pojo.entity.WebhookDelivery;
import online.longlian.app.pojo.entity.WebhookEndpoint;
import online.longlian.app.scheduled.task.WebhookCleanupTask;
import online.longlian.common.enumeration.WebhookDeliveryStatus;
import online.longlian.common.enumeration.WebhookEndpointStatus;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrgWebhookServiceTest {

    @BeforeAll
    static void initMybatisLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, WebhookDelivery.class);
        TableInfoHelper.initTableInfo(assistant, OutboxMessage.class);
        TableInfoHelper.initTableInfo(assistant, DomainEvent.class);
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
                new ObjectMapper(),
                clock);

        WebhookEndpoint endpoint = WebhookEndpoint.builder()
                .id(10L)
                .orgId(1L)
                .url("https://hooks.example.com/test")
                .secretEncrypted("cipher")
                .status(WebhookEndpointStatus.ENABLED)
                .build();
        when(endpointMapper.selectById(10L)).thenReturn(endpoint);

        when(deliveryClient.send(eq("https://hooks.example.com/test"), eq("cipher"), eq("webhook.ping"), anyString(), anyString()))
                .thenReturn(new WebhookHttpResult(200, 15, "ok"));
        WebhookTestResultBO ok = service.testPing(1L, 10L, 99L);
        assertThat(ok.success()).isTrue();
        assertThat(ok.httpStatus()).isEqualTo(200);
        assertThat(ok.errorMessage()).isNull();

        when(deliveryClient.send(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new WebhookHttpResult(503, 25, "bad gateway"));
        WebhookTestResultBO failHttp = service.testPing(1L, 10L, 99L);
        assertThat(failHttp.success()).isFalse();
        assertThat(failHttp.errorMessage()).isEqualTo("HTTP 503");

        when(deliveryClient.send(anyString(), anyString(), anyString(), anyString(), anyString()))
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
                new ObjectMapper(),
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
}
