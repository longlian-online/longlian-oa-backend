package online.longlian.app.infra.event;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import online.longlian.app.mapper.DomainEventMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class DomainEventBusTest {

    @BeforeAll
    static void initTable() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                online.longlian.app.pojo.entity.DomainEvent.class);
    }

    @Test
    void shouldPersistDomainEventAndPublishToSpringEventPublisher() {
        DomainEventMapper mapper = mock(DomainEventMapper.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        Clock fixed = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC);
        DomainEventBus bus = new DomainEventBus(mapper, publisher, JsonMapper.builder().build(), fixed);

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
        verify(publisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getId()).isEqualTo(entityCaptor.getValue().getId());
    }
}
