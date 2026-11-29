package online.longlian.app.infra.outbox;

import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.OutboxMessageMapper;
import online.longlian.app.pojo.entity.OutboxMessage;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class OutboxService {

    private final OutboxMessageMapper outboxMessageMapper;

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void enqueueAll(List<OutboxMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return;
        }
        for (OutboxMessage message : messages) {
            outboxMessageMapper.insert(message);
        }
    }
}
