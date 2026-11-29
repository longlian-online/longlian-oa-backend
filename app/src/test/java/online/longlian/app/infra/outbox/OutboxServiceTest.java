package online.longlian.app.infra.outbox;

import online.longlian.app.mapper.OutboxMessageMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class OutboxServiceTest {

    @Mock
    private OutboxMessageMapper outboxMessageMapper;

    @Test
    void shouldSkipEmptyOrNullBatch() {
        OutboxService service = new OutboxService(outboxMessageMapper);
        service.enqueueAll(null);
        service.enqueueAll(List.of());
        verifyNoInteractions(outboxMessageMapper);
    }
}
