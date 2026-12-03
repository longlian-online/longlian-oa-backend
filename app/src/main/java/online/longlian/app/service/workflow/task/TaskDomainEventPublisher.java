package online.longlian.app.service.workflow.task;

import lombok.RequiredArgsConstructor;
import online.longlian.app.infra.event.DomainEvent;
import online.longlian.app.infra.event.DomainEventBus;
import online.longlian.app.infra.event.DomainEventPayloads;
import online.longlian.app.infra.webhook.WebhookEventCatalog;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceRejectResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceSubmitResultBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.service.user.UserSummaryResolver;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 任务域领域事件发布器：统一封装任务流转与进度解锁事件的载荷组装与发布。
 */
@Component
@RequiredArgsConstructor
class TaskDomainEventPublisher {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final DomainEventBus domainEventBus;
    private final UserSummaryResolver userSummaryResolver;
    private final ItemMapper itemMapper;
    private final ItemTaskNodeMapper itemTaskNodeMapper;
    private final Clock clock;

    void publishClaimed(TaskInstance instance, Project project, Long userId) {
        String nickname = resolveNickname(userId);
        publishTaskEvent(instance, project, WebhookEventCatalog.TASK_CLAIMED, userId, nickname,
                LocalDateTime.now(clock), payload -> payload.put("assignee", DomainEventPayloads.userRef(userId, nickname)));
    }

    void publishAbandoned(TaskInstance instance, Project project, Long actorUserId, Long previousAssigneeId) {
        Map<Long, UserSummaryBO> users = resolveUsers(actorUserId, previousAssigneeId);
        String actorNickname = nicknameFrom(users, actorUserId);
        String prevNickname = nicknameFrom(users, previousAssigneeId);
        publishTaskEvent(instance, project, WebhookEventCatalog.TASK_ABANDONED, actorUserId, actorNickname,
                LocalDateTime.now(clock),
                payload -> payload.put("previousAssignee", DomainEventPayloads.userRef(previousAssigneeId, prevNickname)));
    }

    void publishRejected(TaskInstance instance, Project project, Long actorUserId,
                         Long previousAssigneeId, TaskInstanceRejectResultBO result, String reviewComment) {
        Map<Long, UserSummaryBO> users = resolveUsers(actorUserId, previousAssigneeId);
        String actorNickname = nicknameFrom(users, actorUserId);
        String assigneeNickname = nicknameFrom(users, previousAssigneeId);
        publishTaskEvent(instance, project, WebhookEventCatalog.TASK_REJECTED, actorUserId, actorNickname,
                result.getTriggeredAt(), payload -> {
                    payload.put("assignee", DomainEventPayloads.userRef(previousAssigneeId, assigneeNickname));
                    payload.put("submissionId", result.getSubmissionId() != null ? Long.toString(result.getSubmissionId()) : null);
                    payload.put("reviewComment", reviewComment);
                });
    }

    void publishSubmitted(TaskInstance instance, Project project,
                          TaskInstanceSubmitResultBO result, Long actorUserId, boolean isProxySubmit) {
        String actorNickname = resolveNickname(actorUserId);
        publishTaskEvent(instance, project, WebhookEventCatalog.TASK_SUBMITTED, actorUserId, actorNickname,
                result.getTriggeredAt(), payload -> {
                    payload.put("submissionId", result.getSubmissionId() != null ? Long.toString(result.getSubmissionId()) : null);
                    payload.put("isProxySubmit", isProxySubmit);
                    payload.put("fields", result.getFormFields() != null ? result.getFormFields() : List.of());
                });
    }

    void publishUnlocked(TaskInstance triggerInstance, Project project, List<TaskInstance> unlockedTasks,
                         List<Long> unlockedNodeIds, Long actorUserId, LocalDateTime occurredAt) {
        Item item = itemMapper.selectById(triggerInstance.getItemId());
        Map<Long, ItemTaskNode> nodeMap = itemTaskNodeMapper.selectBatchIds(unlockedNodeIds).stream()
                .collect(Collectors.toMap(ItemTaskNode::getId, n -> n));
        List<Long> userIds = unlockedTasks.stream()
                .map(TaskInstance::getAssigneeId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, UserSummaryBO> assignees = userSummaryResolver.resolveByIds(userIds);
        List<Map<String, Object>> taskRefs = unlockedTasks.stream().map(t -> {
            Map<String, Object> ref = new LinkedHashMap<>();
            ItemTaskNode node = nodeMap.get(t.getItemTaskNodeId());
            ref.put("taskInstanceId", Long.toString(t.getId()));
            ref.put("nodeName", node != null ? node.getName() : null);
            ref.put("assignee", DomainEventPayloads.userRef(t.getAssigneeId(), nicknameFrom(assignees, t.getAssigneeId())));
            return ref;
        }).toList();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", DomainEventPayloads.projectRef(project.getId(), project.getTitle(), project.getCoverFileId()));
        payload.put("item", DomainEventPayloads.itemRef(triggerInstance.getItemId(), item != null ? item.getTitle() : null));
        payload.put("tasks", taskRefs);
        payload.put("unlockedAt", occurredAt.format(TIME_FORMATTER));
        domainEventBus.publish(DomainEvent.builder()
                .orgId(project.getOrgId())
                .eventType(WebhookEventCatalog.TASK_UNLOCKED)
                .actorId(actorUserId)
                .actorNickname(resolveNickname(actorUserId))
                .resourceType("item")
                .resourceId(triggerInstance.getItemId())
                .payload(payload)
                .occurredAt(occurredAt)
                .build());
    }

    void publishItemCompleted(TaskInstance triggerInstance, Project project, Long actorUserId, LocalDateTime occurredAt) {
        Item item = itemMapper.selectById(triggerInstance.getItemId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", DomainEventPayloads.projectRef(project.getId(), project.getTitle(), project.getCoverFileId()));
        payload.put("item", DomainEventPayloads.itemRef(triggerInstance.getItemId(), item != null ? item.getTitle() : null));
        payload.put("completedAt", occurredAt.format(TIME_FORMATTER));
        domainEventBus.publish(DomainEvent.builder()
                .orgId(project.getOrgId())
                .eventType(WebhookEventCatalog.ITEM_COMPLETED)
                .actorId(actorUserId)
                .actorNickname(resolveNickname(actorUserId))
                .resourceType("item")
                .resourceId(triggerInstance.getItemId())
                .payload(payload)
                .occurredAt(occurredAt)
                .build());
    }

    private void publishTaskEvent(TaskInstance instance, Project project, String eventType,
                                Long actorId, String actorNickname, LocalDateTime occurredAt,
                                Consumer<Map<String, Object>> customizer) {
        Item item = itemMapper.selectById(instance.getItemId());
        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", DomainEventPayloads.projectRef(project.getId(), project.getTitle(), project.getCoverFileId()));
        payload.put("item", DomainEventPayloads.itemRef(instance.getItemId(), item != null ? item.getTitle() : null));
        payload.put("taskInstanceId", Long.toString(instance.getId()));
        payload.put("nodeName", node != null ? node.getName() : null);
        payload.put("revision", (instance.getRevision() != null ? instance.getRevision() : 0L) + 1L);
        customizer.accept(payload);

        domainEventBus.publish(DomainEvent.builder()
                .orgId(project.getOrgId())
                .eventType(eventType)
                .actorId(actorId)
                .actorNickname(actorNickname)
                .resourceType("task_instance")
                .resourceId(instance.getId())
                .payload(payload)
                .occurredAt(occurredAt)
                .build());
    }

    private Map<Long, UserSummaryBO> resolveUsers(Long actorUserId, Long targetUserId) {
        List<Long> ids = targetUserId != null ? List.of(actorUserId, targetUserId) : List.of(actorUserId);
        return userSummaryResolver.resolveByIds(ids);
    }

    private String resolveNickname(Long userId) {
        if (userId == null) {
            return null; // skipcq: TCV-001 空用户防御分支
        }
        return nicknameFrom(userSummaryResolver.resolveByIds(List.of(userId)), userId);
    }

    private static String nicknameFrom(Map<Long, UserSummaryBO> map, Long userId) {
        if (userId == null || map == null) {
            return null;
        }
        UserSummaryBO user = map.get(userId);
        return user != null ? DomainEventPayloads.normalizeNickname(user.nickname()) : null;
    }
}
