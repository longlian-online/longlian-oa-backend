package online.longlian.app.usecase.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.infra.outbox.OutboxService;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.service.organization.member.GroupApplicationApprovedEvent;
import online.longlian.common.enumeration.OutboxMessageStatus;
import online.longlian.common.enumeration.OutboxMessageType;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 在入组审批事务内监听通过事件，写入强制发送邮件的 Outbox 任务。
 */
@Component
@RequiredArgsConstructor
class GroupApplicationApprovedEventListener {

    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;

    @EventListener
    public void onApproved(GroupApplicationApprovedEvent event) {
        OutboxMessage message = OutboxMessage.builder()
                .type(OutboxMessageType.GROUP_APPLICATION_APPROVED_EMAIL)
                .dedupeKey(Long.toString(event.applicationId()))
                .payload(serializePayload(event))
                .status(OutboxMessageStatus.PENDING)
                .attemptCount(0)
                .availableAt(event.approvedAt())
                .createdAt(event.approvedAt())
                .updatedAt(event.approvedAt())
                .build();
        outboxService.enqueueAll(List.of(message));
    }

    private String serializePayload(GroupApplicationApprovedEvent event) {
        try {
            return objectMapper.writeValueAsString(new GroupApplicationApprovedPayload(
                    event.applicationId(), event.orgId(), event.userId()));
        } catch (JsonProcessingException exception) { // skipcq: TCV-001 标量 record 序列化不会失败
            throw new IllegalStateException("入组申请通过邮件 payload 序列化失败", exception); // skipcq: TCV-001
        }
    }
}
