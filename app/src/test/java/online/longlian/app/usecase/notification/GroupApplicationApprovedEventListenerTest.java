package online.longlian.app.usecase.notification;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import online.longlian.app.infra.outbox.OutboxService;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.service.organization.member.GroupApplicationApprovedEvent;
import online.longlian.common.enumeration.OutboxMessageStatus;
import online.longlian.common.enumeration.OutboxMessageType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class GroupApplicationApprovedEventListenerTest {

    @Mock private OutboxService outboxService;
    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    void shouldEnqueueOutboxMessageWhenApplicationApproved() throws Exception {
        GroupApplicationApprovedEventListener listener = new GroupApplicationApprovedEventListener(outboxService, objectMapper);
        LocalDateTime approvedAt = LocalDateTime.of(2026, 12, 2, 22, 50);

        listener.onApproved(new GroupApplicationApprovedEvent(88L, 10L, 5L, approvedAt));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<OutboxMessage>> captor = ArgumentCaptor.forClass(List.class);
        verify(outboxService).enqueueAll(captor.capture());
        assertThat(captor.getValue()).singleElement().satisfies(message -> {
            assertThat(message.getType()).isEqualTo(OutboxMessageType.GROUP_APPLICATION_APPROVED_EMAIL);
            assertThat(message.getDedupeKey()).isEqualTo("88");
            assertThat(message.getStatus()).isEqualTo(OutboxMessageStatus.PENDING);
            assertThat(message.getAttemptCount()).isZero();
            assertThat(message.getAvailableAt()).isEqualTo(approvedAt);
            assertThat(message.getCreatedAt()).isEqualTo(approvedAt);
            assertThat(message.getUpdatedAt()).isEqualTo(approvedAt);
            GroupApplicationApprovedPayload payload = objectMapper.readValue(
                    message.getPayload(), GroupApplicationApprovedPayload.class);
            assertThat(payload).isEqualTo(new GroupApplicationApprovedPayload(88L, 10L, 5L));
        });
    }
}
