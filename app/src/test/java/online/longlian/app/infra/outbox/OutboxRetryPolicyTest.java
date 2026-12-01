package online.longlian.app.infra.outbox;

import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.common.enumeration.OutboxMessageType;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxRetryPolicyTest {

    @Test
    void shouldComputeSevenDaysCappedSixHoursScheduleAndRespectDeadline() {
        OutboxRetryPolicy policy = OutboxRetryPolicy.sevenDaysCappedSixHours(Duration.ofDays(7));
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 1, 0, 0);

        assertThat(policy.nextRetryAt(OutboxMessage.builder().attemptCount(1).build(), createdAt)).isEmpty();
        assertThat(policy.nextRetryAt(OutboxMessage.builder().createdAt(createdAt).attemptCount(1).build(), createdAt))
                .contains(createdAt.plusMinutes(1));
        assertThat(policy.nextRetryAt(OutboxMessage.builder().createdAt(createdAt).attemptCount(2).build(), createdAt))
                .contains(createdAt.plusMinutes(5));
        assertThat(policy.nextRetryAt(OutboxMessage.builder().createdAt(createdAt).attemptCount(3).build(), createdAt))
                .contains(createdAt.plusMinutes(15));
        assertThat(policy.nextRetryAt(OutboxMessage.builder().createdAt(createdAt).attemptCount(4).build(), createdAt))
                .contains(createdAt.plusMinutes(60));
        assertThat(policy.nextRetryAt(OutboxMessage.builder().createdAt(createdAt).attemptCount(5).build(), createdAt))
                .contains(createdAt.plusHours(3));
        assertThat(policy.nextRetryAt(OutboxMessage.builder().createdAt(createdAt).attemptCount(6).build(), createdAt))
                .contains(createdAt.plusHours(6));
        assertThat(policy.nextRetryAt(OutboxMessage.builder().createdAt(createdAt).attemptCount(10).build(), createdAt.plusDays(7)))
                .isEmpty();

        OutboxHandler handler = new OutboxHandler() {
            @Override
            public OutboxMessageType type() {
                return OutboxMessageType.INBOX_EMAIL;
            }

            @Override
            public void deliver(OutboxMessage message, LocalDateTime executeTime) {
            }
        };
        assertThat(handler.retryPolicy()).isSameAs(OutboxRetryPolicy.DEFAULT);
    }
}
