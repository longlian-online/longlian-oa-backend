package online.longlian.app.usecase.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.common.properties.SmtpMailProperties;
import online.longlian.app.infra.outbox.OutboxService;
import online.longlian.app.pojo.entity.OutboxMessage;
import online.longlian.app.pojo.entity.UserNotification;
import online.longlian.common.enumeration.InboxNotificationKind;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InboxEmailOutboxWriterTest {
    @Mock OutboxService outboxService;
    @Mock CollaborationNotificationRegistry registry;
    final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldEnqueueOneInboxEmailPerNotificationWhenPolicyIsIndividual() throws Exception {
        LocalDateTime createdAt = LocalDateTime.of(2026, 10, 23, 8, 0);
        InboxEmailOutboxWriter writer = new InboxEmailOutboxWriter(outboxService, objectMapper);
        writer.enqueue(8L, List.of(
                notification(11L, 4L, InboxNotificationKind.TASK_READY, 202L, 1L, createdAt),
                notification(12L, 3L, InboxNotificationKind.ITEM_COMPLETED, 100L, 2L, createdAt.plusMinutes(1))));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<OutboxMessage>> captor = ArgumentCaptor.forClass(List.class);
        verify(outboxService).enqueueAll(captor.capture());
        List<OutboxMessage> messages = captor.getValue();
        assertThat(messages).hasSize(2);
        assertSingleMessage(messages.get(0), "11", createdAt, 11L, 8L, 4L, "TASK_READY", 202L);
        assertSingleMessage(messages.get(1), "12", createdAt.plusMinutes(1), 12L, 8L, 3L, "ITEM_COMPLETED", 100L);
    }

    @Test
    void shouldGroupAndPreChunkSharedPolicyNotificationsWhileDowngradingSingleRecipientRemainder() throws Exception {
        LocalDateTime createdAt = LocalDateTime.of(2026, 10, 23, 9, 0);
        when(registry.emailGroupingPolicy(InboxNotificationKind.DELETION_REQUEST))
                .thenReturn(EmailGroupingPolicy.SHARED_TO);
        when(registry.emailGroupingPolicy(InboxNotificationKind.JOIN_APPLICATION))
                .thenReturn(EmailGroupingPolicy.SHARED_TO);
        when(registry.emailGroupingPolicy(InboxNotificationKind.TASK_ASSIGNED))
                .thenReturn(EmailGroupingPolicy.INDIVIDUAL);

        SmtpMailProperties mailProps = new SmtpMailProperties();
        mailProps.setMaxRecipientsPerMail(2);
        InboxEmailOutboxWriter writer = new InboxEmailOutboxWriter(outboxService, objectMapper, registry, mailProps);

        // 5 名管理员收同一删除申请（按上限 2 切成 2 + 2 + 1，最后 1 人自动退回单发 INBOX_EMAIL）
        // 1 名管理员收入组申请（组内仅 1 人，直接退回单发 INBOX_EMAIL）
        // 1 名组员收任务分配（INDIVIDUAL 单发）
        writer.enqueue(8L, List.of(
                notification(105L, 50L, InboxNotificationKind.DELETION_REQUEST, 56L, 56L, createdAt),
                notification(102L, 20L, InboxNotificationKind.DELETION_REQUEST, 56L, 56L, createdAt),
                notification(104L, 40L, InboxNotificationKind.DELETION_REQUEST, 56L, 56L, createdAt),
                notification(101L, 10L, InboxNotificationKind.DELETION_REQUEST, 56L, 56L, createdAt),
                notification(103L, 30L, InboxNotificationKind.DELETION_REQUEST, 56L, 56L, createdAt),
                notification(201L, 10L, InboxNotificationKind.JOIN_APPLICATION, 77L, 77L, createdAt),
                notification(301L, 99L, InboxNotificationKind.TASK_ASSIGNED, 88L, 88L, createdAt)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<OutboxMessage>> captor = ArgumentCaptor.forClass(List.class);
        verify(outboxService).enqueueAll(captor.capture());
        List<OutboxMessage> messages = captor.getValue();
        // 顺序：先 INDIVIDUAL(301)，再 DELETION_REQUEST 的 3 片(101+102 群发, 103+104 群发, 105 单发)，最后 JOIN_APPLICATION 单人(201)
        assertThat(messages).hasSize(5);

        assertSingleMessage(messages.get(0), "301", createdAt, 301L, 8L, 99L, "TASK_ASSIGNED", 88L);

        OutboxMessage chunk0 = messages.get(1);
        assertThat(chunk0.getType()).isEqualTo(OutboxMessageType.INBOX_GROUP_EMAIL);
        assertThat(chunk0.getDedupeKey()).isEqualTo("101");
        InboxGroupEmailPayload payload0 = objectMapper.readValue(chunk0.getPayload(), InboxGroupEmailPayload.class);
        assertThat(payload0.orgId()).isEqualTo(8L);
        assertThat(payload0.kind()).isEqualTo(InboxNotificationKind.DELETION_REQUEST);
        assertThat(payload0.sourceId()).isEqualTo(56L);
        assertThat(payload0.groupingPolicy()).isEqualTo(EmailGroupingPolicy.SHARED_TO);
        assertThat(payload0.recipients()).containsExactly(
                new InboxGroupEmailRecipient(10L, 101L),
                new InboxGroupEmailRecipient(20L, 102L));

        OutboxMessage chunk1 = messages.get(2);
        assertThat(chunk1.getType()).isEqualTo(OutboxMessageType.INBOX_GROUP_EMAIL);
        assertThat(chunk1.getDedupeKey()).isEqualTo("103");
        InboxGroupEmailPayload payload1 = objectMapper.readValue(chunk1.getPayload(), InboxGroupEmailPayload.class);
        assertThat(payload1.recipients()).containsExactly(
                new InboxGroupEmailRecipient(30L, 103L),
                new InboxGroupEmailRecipient(40L, 104L));

        assertSingleMessage(messages.get(3), "105", createdAt, 105L, 8L, 50L, "DELETION_REQUEST", 56L);
        assertSingleMessage(messages.get(4), "201", createdAt, 201L, 8L, 10L, "JOIN_APPLICATION", 77L);
    }

    @Test
    void shouldIsolateGroupsBySourceIdAndTriggerIdAndRespectDefaultTwentyFiveChunkSize() throws Exception {
        LocalDateTime createdAt = LocalDateTime.of(2026, 10, 23, 10, 0);
        when(registry.emailGroupingPolicy(InboxNotificationKind.DELETION_REQUEST))
                .thenReturn(EmailGroupingPolicy.SHARED_TO);
        InboxEmailOutboxWriter writer = new InboxEmailOutboxWriter(
                outboxService, objectMapper, registry, new SmtpMailProperties());

        // 不同 sourceId (56 vs 57) 与不同 triggerId (56 vs 58) 不得跨单合封
        writer.enqueue(8L, List.of(
                notification(11L, 1L, InboxNotificationKind.DELETION_REQUEST, 56L, 56L, createdAt),
                notification(12L, 2L, InboxNotificationKind.DELETION_REQUEST, 56L, 56L, createdAt),
                notification(13L, 1L, InboxNotificationKind.DELETION_REQUEST, 57L, 57L, createdAt),
                notification(14L, 2L, InboxNotificationKind.DELETION_REQUEST, 57L, 57L, createdAt),
                notification(15L, 1L, InboxNotificationKind.DELETION_REQUEST, 56L, 58L, createdAt),
                notification(16L, 2L, InboxNotificationKind.DELETION_REQUEST, 56L, 58L, createdAt)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<OutboxMessage>> isolatedCaptor = ArgumentCaptor.forClass(List.class);
        verify(outboxService).enqueueAll(isolatedCaptor.capture());
        assertThat(isolatedCaptor.getValue())
                .hasSize(3)
                .extracting(OutboxMessage::getDedupeKey)
                .containsExactly("11", "13", "15");

        // 默认上限 25：26 名收件人切为 25 (INBOX_GROUP_EMAIL) + 1 (INBOX_EMAIL)
        List<UserNotification> twentySix = java.util.stream.LongStream.rangeClosed(1, 26)
                .mapToObj(i -> notification(500L + i, i, InboxNotificationKind.DELETION_REQUEST, 90L, 90L, createdAt))
                .toList();
        org.mockito.Mockito.clearInvocations(outboxService);
        writer.enqueue(8L, twentySix);
        verify(outboxService).enqueueAll(isolatedCaptor.capture());
        List<OutboxMessage> defaultChunks = isolatedCaptor.getValue();
        assertThat(defaultChunks).hasSize(2);
        assertThat(defaultChunks.get(0).getType()).isEqualTo(OutboxMessageType.INBOX_GROUP_EMAIL);
        InboxGroupEmailPayload firstChunk = objectMapper.readValue(
                defaultChunks.get(0).getPayload(), InboxGroupEmailPayload.class);
        assertThat(firstChunk.recipients()).hasSize(25);
        assertSingleMessage(defaultChunks.get(1), "526", createdAt, 526L, 8L, 26L, "DELETION_REQUEST", 90L);
    }

    @Test
    void shouldIgnoreNullOrEmptyNotificationsAndNotSwallowSerializationFailure() throws Exception {
        InboxEmailOutboxWriter emptyWriter = new InboxEmailOutboxWriter(outboxService, objectMapper);
        emptyWriter.enqueue(1L, List.of());
        emptyWriter.enqueue(1L, null);
        verifyNoInteractions(outboxService);

        ObjectMapper failing = mock(ObjectMapper.class);
        when(failing.writeValueAsString(any())).thenThrow(new JsonProcessingException("bad") {
        });
        InboxEmailOutboxWriter writer = new InboxEmailOutboxWriter(outboxService, failing);

        assertThatThrownBy(() -> writer.enqueue(1L, List.of(
                notification(11L, 4L, InboxNotificationKind.TASK_READY, 202L, 1L, LocalDateTime.of(2026, 10, 23, 8, 0)))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("站内通知邮件 payload 序列化失败");
        verifyNoInteractions(outboxService);
    }

    private void assertSingleMessage(OutboxMessage message, String dedupeKey, LocalDateTime createdAt,
                                     long notificationId, long orgId, long recipientUserId,
                                     String kind, long sourceId) throws Exception {
        assertThat(message.getType()).isEqualTo(OutboxMessageType.INBOX_EMAIL);
        assertThat(message.getDedupeKey()).isEqualTo(dedupeKey);
        assertThat(message.getStatus()).isEqualTo(OutboxMessageStatus.PENDING);
        assertThat(message.getAttemptCount()).isZero();
        assertThat(message.getAvailableAt()).isEqualTo(createdAt);
        JsonNode payload = objectMapper.readTree(message.getPayload());
        assertThat(payload.get("notificationId").asLong()).isEqualTo(notificationId);
        assertThat(payload.get("orgId").asLong()).isEqualTo(orgId);
        assertThat(payload.get("recipientUserId").asLong()).isEqualTo(recipientUserId);
        assertThat(payload.get("kind").asText()).isEqualTo(kind);
        assertThat(payload.get("sourceId").asLong()).isEqualTo(sourceId);
    }

    private static UserNotification notification(long id, long recipientUserId, InboxNotificationKind kind,
                                                 long sourceId, long triggerId, LocalDateTime createdAt) {
        return UserNotification.builder().id(id).orgId(1L).recipientUserId(recipientUserId).kind(kind)
                .sourceId(sourceId).triggerId(triggerId).createdAt(createdAt).build();
    }
}
