package online.longlian.app.infra.event;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.mapper.DomainEventMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class DomainEventBusImplTest {

    @BeforeAll
    static void initTable() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                online.longlian.app.pojo.entity.DomainEvent.class);
    }

    @Test
    void shouldPersistDomainEventAndNotifySubscribers() {
        DomainEventMapper mapper = mock(DomainEventMapper.class);
        DomainEventSubscriber subscriber = mock(DomainEventSubscriber.class);
        Clock fixed = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC);
        DomainEventBusImpl bus = new DomainEventBusImpl(mapper, List.of(subscriber), new ObjectMapper(), fixed);

        bus.publish(DomainEvent.builder()
                .orgId(10L)
                .eventType("project.created")
                .actorId(20L)
                .actorNickname("小王")
                .resourceType("project")
                .resourceId(30L)
                .payload(Map.of("title", "新企划"))
                .build());

        ArgumentCaptor<online.longlian.app.pojo.entity.DomainEvent> entityCaptor =
                ArgumentCaptor.forClass(online.longlian.app.pojo.entity.DomainEvent.class);
        verify(mapper).insert(entityCaptor.capture());
        assertThat(entityCaptor.getValue().getId()).isNotNull();
        assertThat(entityCaptor.getValue().getEventType()).isEqualTo("project.created");
        assertThat(entityCaptor.getValue().getPayload()).contains("新企划");

        ArgumentCaptor<DomainEvent> eventCaptor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(subscriber).onEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getId()).isEqualTo(entityCaptor.getValue().getId());
    }
}
