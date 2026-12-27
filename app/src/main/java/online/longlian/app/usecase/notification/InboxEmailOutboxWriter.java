package online.longlian.app.usecase.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.common.properties.SmtpMailProperties;
import online.longlian.app.infra.outbox.OutboxService;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.pojo.entity.UserNotification;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.OutboxMessageStatus;
import online.longlian.common.enumeration.OutboxMessageType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 协作通知邮件 Outbox 入队编排器：
 * 根据各通知类型在 {@link CollaborationNotificationSpec#emailGroupingPolicy()} 声明的投递策略，
 * 自动分流单发邮件（{@code INBOX_EMAIL}）与预分片群发邮件（{@code INBOX_GROUP_EMAIL}）。
 */
@Component
class InboxEmailOutboxWriter {
    private static final int DEFAULT_MAX_RECIPIENTS_PER_MAIL = 25;

    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;
    private final CollaborationNotificationRegistry registry;
    private final SmtpMailProperties smtpMailProperties;

    @Autowired
    InboxEmailOutboxWriter(OutboxService outboxService,
                           ObjectMapper objectMapper,
                           CollaborationNotificationRegistry registry,
                           SmtpMailProperties smtpMailProperties) {
        this.outboxService = outboxService;
        this.objectMapper = objectMapper;
        this.registry = registry;
        this.smtpMailProperties = smtpMailProperties;
    }

    InboxEmailOutboxWriter(OutboxService outboxService, ObjectMapper objectMapper) {
        this(outboxService, objectMapper, null, null);
    }

    public void enqueue(Long orgId, List<UserNotification> notifications) {
        if (notifications == null || notifications.isEmpty()) {
            return;
        }
        List<OutboxMessage> messages = new ArrayList<>(notifications.size());
        Map<GroupKey, List<UserNotification>> grouped = new LinkedHashMap<>();

        for (UserNotification notification : notifications) {
            EmailGroupingPolicy policy = resolvePolicy(notification.getKind());
            if (policy == EmailGroupingPolicy.INDIVIDUAL) {
                messages.add(buildSingleMessage(orgId, notification));
            } else {
                GroupKey key = new GroupKey(
                        notification.getKind(),
                        notification.getSourceId(),
                        notification.getTriggerId(),
                        policy);
                grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(notification);
            }
        }

        int chunkSize = resolveChunkSize();
        for (Map.Entry<GroupKey, List<UserNotification>> entry : grouped.entrySet()) {
            List<UserNotification> members = entry.getValue();
            if (members.size() == 1) {
                messages.add(buildSingleMessage(orgId, members.get(0)));
                continue;
            }
            List<UserNotification> ordered = members.stream()
                    .sorted(Comparator.comparing(UserNotification::getRecipientUserId)
                            .thenComparing(UserNotification::getId))
                    .toList();
            for (int start = 0; start < ordered.size(); start += chunkSize) {
                int end = Math.min(start + chunkSize, ordered.size());
                List<UserNotification> chunk = ordered.subList(start, end);
                if (chunk.size() == 1) {
                    messages.add(buildSingleMessage(orgId, chunk.get(0)));
                } else {
                    messages.add(buildGroupMessage(orgId, entry.getKey(), chunk));
                }
            }
        }

        outboxService.enqueueAll(messages);
    }

    private EmailGroupingPolicy resolvePolicy(InboxNotificationKind kind) {
        if (registry == null) {
            return EmailGroupingPolicy.INDIVIDUAL;
        }
        return registry.emailGroupingPolicy(kind);
    }

    private int resolveChunkSize() {
        if (smtpMailProperties == null) {
            return DEFAULT_MAX_RECIPIENTS_PER_MAIL;
        }
        return Math.max(1, smtpMailProperties.getMaxRecipientsPerMail());
    }

    private OutboxMessage buildSingleMessage(Long orgId, UserNotification notification) {
        return OutboxMessage.builder()
                .type(OutboxMessageType.INBOX_EMAIL)
                .dedupeKey(Long.toString(notification.getId()))
                .payload(writeJson(new InboxEmailPayload(
                        notification.getId(),
                        orgId,
                        notification.getRecipientUserId(),
                        notification.getKind(),
                        notification.getSourceId())))
                .status(OutboxMessageStatus.PENDING)
                .attemptCount(0)
                .availableAt(notification.getCreatedAt())
                .createdAt(notification.getCreatedAt())
                .updatedAt(notification.getCreatedAt())
                .build();
    }

    private OutboxMessage buildGroupMessage(Long orgId, GroupKey key, List<UserNotification> chunk) {
        UserNotification anchor = chunk.get(0);
        LocalDateTime createdAt = anchor.getCreatedAt();
        List<InboxGroupEmailPayload.RecipientEntry> entries = chunk.stream()
                .map(n -> new InboxGroupEmailPayload.RecipientEntry(n.getRecipientUserId(), n.getId()))
                .toList();
        return OutboxMessage.builder()
                .type(OutboxMessageType.INBOX_GROUP_EMAIL)
                .dedupeKey(Long.toString(anchor.getId()))
                .payload(writeJson(new InboxGroupEmailPayload(
                        orgId,
                        key.kind(),
                        key.sourceId(),
                        key.policy(),
                        entries)))
                .status(OutboxMessageStatus.PENDING)
                .attemptCount(0)
                .availableAt(createdAt)
                .createdAt(createdAt)
                .updatedAt(createdAt)
                .build();
    }

    private String writeJson(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("站内通知邮件 payload 序列化失败", exception);
        }
    }

    private record GroupKey(
            InboxNotificationKind kind,
            Long sourceId,
            Long triggerId,
            EmailGroupingPolicy policy
    ) {
    }
}
