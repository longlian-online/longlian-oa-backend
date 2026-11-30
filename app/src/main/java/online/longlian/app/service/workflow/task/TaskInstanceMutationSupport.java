package online.longlian.app.service.workflow.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.event.DomainEvent;
import online.longlian.app.infra.event.DomainEventBus;
import online.longlian.app.infra.event.DomainEventPayloads;
import online.longlian.app.infra.webhook.WebhookEventCatalog;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceRejectResultBO;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskFlowMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.pojo.bo.notification.NotificationBatchCreateParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationCreateBO;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceSubmitResultBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskFlow;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.usecase.notification.InboxNotificationService;
import online.longlian.app.service.project.PlanningAccessPolicy;
import online.longlian.app.service.workflow.task.stage.StageUnlockPolicy;
import online.longlian.app.infra.audit.UserOperationLogService;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.ItemStatus;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TaskInstanceStatus;
import online.longlian.common.enumeration.UserOperationType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/**
 * 任务实例写路径公共支撑：任务流行锁事务模板、归属结构校验、进度通知、项目重开与负责人操作审计。
 */
@Component
@RequiredArgsConstructor
class TaskInstanceMutationSupport {

    private final TaskInstanceMapper taskInstanceMapper;
    private final ItemMapper itemMapper;
    private final ProjectMapper projectMapper;
    private final ItemTaskNodeMapper itemTaskNodeMapper;
    private final ItemTaskFlowMapper itemTaskFlowMapper;
    private final UserOperationLogService operationLogService;
    private final OrganizationMembershipService organizationMembershipService;
    private final PlanningAccessPolicy planningAccessPolicy;
    private final PlatformTransactionManager transactionManager;
    private final InboxNotificationService inboxNotificationService;
    private final DomainEventBus domainEventBus;
    private final UserSummaryResolver userSummaryResolver;
    private final Clock clock;

    boolean managesPlanning(Project project, Long userId) {
        return planningAccessPolicy.isManager(project, userId);
    }

    /**
     * 三种正式提交的共同流程：先完成各自的提交写入，再发进度通知并记录操作日志。
     */
    void submitAndRecord(Long instanceId, Long orgId, Long validatedUserId, Long notifiedUserId,
                         BiFunction<TaskInstance, Project, TaskInstanceSubmitResultBO> submit,
                         BiConsumer<TaskInstance, TaskInstanceSubmitResultBO> record) {
        mutateTask(instanceId, orgId, validatedUserId, (instance, project) -> {
            TaskInstanceSubmitResultBO result = submit.apply(instance, project);
            Long actorId = validatedUserId != null ? validatedUserId : notifiedUserId;
            boolean isProxySubmit = validatedUserId != null;
            publishTaskSubmitted(instance, project, result, actorId, isProxySubmit);
            recordProgressNotifications(instance, project, result, notifiedUserId);
            record.accept(instance, result);
            return null;
        });
    }

    /**
     * 每个 item 的任务流唯一；先锁任务流行，避免阻塞项目本身的普通字段更新。
     */
    <T> T mutateTask(Long instanceId, Long orgId, Long validatedUserId,
                     BiFunction<TaskInstance, Project, T> mutation) {
        TaskInstance locator = taskInstanceMapper.selectById(instanceId);
        if (locator == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务实例不存在");
        }
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transaction.execute(status -> {
            ItemTaskFlow flow = itemTaskFlowMapper.selectOne(new LambdaQueryWrapper<ItemTaskFlow>()
                    .eq(ItemTaskFlow::getItemId, locator.getItemId())
                    .last("FOR UPDATE"));
            if (flow == null) {
                throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "任务归属不一致，不可操作");
            }
            TaskInstance instance = taskInstanceMapper.selectById(instanceId);
            if (instance == null) {
                throw new AppException(ResultCode.DATA_NOT_EXIT, "任务实例不存在");
            }
            if (!Objects.equals(locator.getItemId(), instance.getItemId())
                    || !Objects.equals(locator.getRevision(), instance.getRevision())) {
                throw new AppException(ResultCode.OPERATION_FAIL, "任务状态或归属已变更，请刷新后重试");
            }
            Project project = getAndValidateProject(instance, flow, orgId, validatedUserId);
            return mutation.apply(instance, project);
        });
    }

    /** 已完成项目下的任务被重置或打回后，项目不再满足全部完成，回到进行中。 */
    void reopenCompletedItem(Long itemId) {
        itemMapper.update(null, new LambdaUpdateWrapper<Item>()
                .eq(Item::getId, itemId)
                .eq(Item::getStatus, ItemStatus.COMPLETED)
                .set(Item::getStatus, ItemStatus.IN_PROGRESS)
                .set(Item::getCompletedAt, null)
                .set(Item::getUpdatedAt, LocalDateTime.now(clock)));
    }

    void logOwnerOperation(TaskInstance instance, Long userId, String expectedRevision, String reviewComment,
                           UserOperationType type, String action) {
        logOwnerOperation(instance, userId, expectedRevision, reviewComment, type, action, null);
    }

    void logOwnerOperation(TaskInstance instance, Long userId, String expectedRevision, String reviewComment,
                           UserOperationType type, String action, Long assignedUserId) {
        Map<String, Object> audit = new LinkedHashMap<>();
        audit.put("action", action);
        audit.put("instanceId", instance.getId());
        audit.put("assigneeId", assignedUserId != null ? assignedUserId : instance.getAssigneeId());
        if (reviewComment != null) {
            audit.put("reviewComment", reviewComment);
        }
        audit.put("expectedRevision", expectedRevision);
        audit.put("revision", Long.toString(instance.getRevision() + 1));
        operationLogService.logSynchronously(userId, instance.getProjectId(),
                instance.getItemId(), type, audit);
    }

    private void recordProgressNotifications(TaskInstance instance, Project project,
                                             TaskInstanceSubmitResultBO result, Long actorUserId) {
        List<ItemStageNodeStatusBO> beforeNodes = result.getBeforeNodes();
        List<ItemStageNodeStatusBO> afterNodes = taskInstanceMapper.selectItemStageNodeStatuses(
                List.of(instance.getItemId()));
        List<Long> unlockedNodeIds = afterNodes.stream()
                .filter(node -> !StageUnlockPolicy.isUnlocked(node.getSort(), beforeNodes)
                        && StageUnlockPolicy.isUnlocked(node.getSort(), afterNodes))
                .map(ItemStageNodeStatusBO::getNodeId).toList();
        List<NotificationCreateBO> notifications = new ArrayList<>();
        if (!unlockedNodeIds.isEmpty()) {
            List<TaskInstance> targets = taskInstanceMapper.selectList(new LambdaQueryWrapper<TaskInstance>()
                    .eq(TaskInstance::getItemId, instance.getItemId())
                    .in(TaskInstance::getItemTaskNodeId, unlockedNodeIds)
                    .eq(TaskInstance::getStatus, TaskInstanceStatus.CLAIMED)
                    .isNotNull(TaskInstance::getAssigneeId));
            for (TaskInstance target : targets) {
                if (Objects.equals(target.getAssigneeId(), actorUserId)) {
                    continue;
                }
                notifications.add(new NotificationCreateBO(target.getAssigneeId(), InboxNotificationKind.TASK_READY,
                        target.getId(), result.getSubmissionId(), result.getTriggeredAt()));
            }
        }
        if (!afterNodes.isEmpty() && afterNodes.stream().allMatch(node -> Boolean.TRUE.equals(node.getCompleted()))
                && !beforeNodes.stream().allMatch(node -> Boolean.TRUE.equals(node.getCompleted()))
                && !Objects.equals(project.getCreatorId(), actorUserId)) {
            notifications.add(new NotificationCreateBO(project.getCreatorId(), InboxNotificationKind.ITEM_COMPLETED,
                    instance.getItemId(), result.getSubmissionId(), result.getTriggeredAt()));
        }
        inboxNotificationService.createBatch(new NotificationBatchCreateParamsBO(project.getOrgId(), notifications));

        publishProgressEvents(instance, project, result, actorUserId, beforeNodes, afterNodes, unlockedNodeIds);
    }

    void publishTaskClaimed(TaskInstance instance, Project project, Long userId) {
        Item item = itemMapper.selectById(instance.getItemId());
        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        String nickname = resolveNickname(userId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", DomainEventPayloads.projectRef(project.getId(), project.getTitle(), project.getCoverFileId()));
        payload.put("item", DomainEventPayloads.itemRef(instance.getItemId(), item != null ? item.getTitle() : null));
        payload.put("taskInstanceId", Long.toString(instance.getId()));
        payload.put("nodeName", node != null ? node.getName() : null);
        payload.put("assignee", DomainEventPayloads.userRef(userId, nickname));
        payload.put("revision", nextRevision(instance));
        domainEventBus.publish(DomainEvent.builder()
                .orgId(project.getOrgId())
                .eventType(WebhookEventCatalog.TASK_CLAIMED)
                .actorId(userId)
                .actorNickname(nickname)
                .resourceType("task_instance")
                .resourceId(instance.getId())
                .payload(payload)
                .occurredAt(LocalDateTime.now(clock))
                .build());
    }

    void publishTaskAbandoned(TaskInstance instance, Project project, Long actorUserId, Long previousAssigneeId) {
        Item item = itemMapper.selectById(instance.getItemId());
        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        Map<Long, UserSummaryBO> users = userSummaryResolver.resolveByIds(
                previousAssigneeId != null ? List.of(actorUserId, previousAssigneeId) : List.of(actorUserId));
        String actorNickname = nicknameFrom(users, actorUserId);
        String prevNickname = nicknameFrom(users, previousAssigneeId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", DomainEventPayloads.projectRef(project.getId(), project.getTitle(), project.getCoverFileId()));
        payload.put("item", DomainEventPayloads.itemRef(instance.getItemId(), item != null ? item.getTitle() : null));
        payload.put("taskInstanceId", Long.toString(instance.getId()));
        payload.put("nodeName", node != null ? node.getName() : null);
        payload.put("previousAssignee", DomainEventPayloads.userRef(previousAssigneeId, prevNickname));
        payload.put("revision", nextRevision(instance));
        domainEventBus.publish(DomainEvent.builder()
                .orgId(project.getOrgId())
                .eventType(WebhookEventCatalog.TASK_ABANDONED)
                .actorId(actorUserId)
                .actorNickname(actorNickname)
                .resourceType("task_instance")
                .resourceId(instance.getId())
                .payload(payload)
                .occurredAt(LocalDateTime.now(clock))
                .build());
    }

    void publishTaskRejected(TaskInstance instance, Project project, Long actorUserId,
                             Long previousAssigneeId, TaskInstanceRejectResultBO result, String reviewComment) {
        Item item = itemMapper.selectById(instance.getItemId());
        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        Map<Long, UserSummaryBO> users = userSummaryResolver.resolveByIds(
                previousAssigneeId != null ? List.of(actorUserId, previousAssigneeId) : List.of(actorUserId));
        String actorNickname = nicknameFrom(users, actorUserId);
        String assigneeNickname = nicknameFrom(users, previousAssigneeId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", DomainEventPayloads.projectRef(project.getId(), project.getTitle(), project.getCoverFileId()));
        payload.put("item", DomainEventPayloads.itemRef(instance.getItemId(), item != null ? item.getTitle() : null));
        payload.put("taskInstanceId", Long.toString(instance.getId()));
        payload.put("nodeName", node != null ? node.getName() : null);
        payload.put("assignee", DomainEventPayloads.userRef(previousAssigneeId, assigneeNickname));
        payload.put("submissionId", result.getSubmissionId() != null ? Long.toString(result.getSubmissionId()) : null);
        payload.put("reviewComment", reviewComment);
        payload.put("revision", nextRevision(instance));
        domainEventBus.publish(DomainEvent.builder()
                .orgId(project.getOrgId())
                .eventType(WebhookEventCatalog.TASK_REJECTED)
                .actorId(actorUserId)
                .actorNickname(actorNickname)
                .resourceType("task_instance")
                .resourceId(instance.getId())
                .payload(payload)
                .occurredAt(result.getTriggeredAt())
                .build());
    }

    private void publishTaskSubmitted(TaskInstance instance, Project project,
                                      TaskInstanceSubmitResultBO result, Long actorUserId, boolean isProxySubmit) {
        Item item = itemMapper.selectById(instance.getItemId());
        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        String actorNickname = resolveNickname(actorUserId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", DomainEventPayloads.projectRef(project.getId(), project.getTitle(), project.getCoverFileId()));
        payload.put("item", DomainEventPayloads.itemRef(instance.getItemId(), item != null ? item.getTitle() : null));
        payload.put("taskInstanceId", Long.toString(instance.getId()));
        payload.put("nodeName", node != null ? node.getName() : null);
        payload.put("submissionId", result.getSubmissionId() != null ? Long.toString(result.getSubmissionId()) : null);
        payload.put("revision", nextRevision(instance));
        payload.put("isProxySubmit", isProxySubmit);
        domainEventBus.publish(DomainEvent.builder()
                .orgId(project.getOrgId())
                .eventType(WebhookEventCatalog.TASK_SUBMITTED)
                .actorId(actorUserId)
                .actorNickname(actorNickname)
                .resourceType("task_instance")
                .resourceId(instance.getId())
                .payload(payload)
                .occurredAt(result.getTriggeredAt())
                .build());
    }

    private void publishProgressEvents(TaskInstance instance, Project project, TaskInstanceSubmitResultBO result,
                                       Long actorUserId, List<ItemStageNodeStatusBO> beforeNodes,
                                       List<ItemStageNodeStatusBO> afterNodes, List<Long> unlockedNodeIds) {
        Item item = itemMapper.selectById(instance.getItemId());
        String actorNickname = resolveNickname(actorUserId);
        if (!unlockedNodeIds.isEmpty()) {
            List<TaskInstance> unlockedTasks = taskInstanceMapper.selectList(new LambdaQueryWrapper<TaskInstance>()
                    .eq(TaskInstance::getItemId, instance.getItemId())
                    .in(TaskInstance::getItemTaskNodeId, unlockedNodeIds));
            Map<Long, ItemTaskNode> nodeMap = itemTaskNodeMapper.selectBatchIds(unlockedNodeIds).stream()
                    .collect(java.util.stream.Collectors.toMap(ItemTaskNode::getId, n -> n));
            List<Long> assigneeIds = unlockedTasks.stream()
                    .map(TaskInstance::getAssigneeId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            Map<Long, UserSummaryBO> assignees = userSummaryResolver.resolveByIds(assigneeIds);
            List<Map<String, Object>> taskRefs = unlockedTasks.stream().map(t -> {
                Map<String, Object> ref = new LinkedHashMap<>();
                ItemTaskNode n = nodeMap.get(t.getItemTaskNodeId());
                ref.put("taskInstanceId", Long.toString(t.getId()));
                ref.put("nodeName", n != null ? n.getName() : null);
                ref.put("assignee", DomainEventPayloads.userRef(t.getAssigneeId(), nicknameFrom(assignees, t.getAssigneeId())));
                return ref;
            }).toList();
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("project", DomainEventPayloads.projectRef(project.getId(), project.getTitle(), project.getCoverFileId()));
            payload.put("item", DomainEventPayloads.itemRef(instance.getItemId(), item != null ? item.getTitle() : null));
            payload.put("tasks", taskRefs);
            payload.put("unlockedAt", result.getTriggeredAt().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
            domainEventBus.publish(DomainEvent.builder()
                    .orgId(project.getOrgId())
                    .eventType(WebhookEventCatalog.TASK_UNLOCKED)
                    .actorId(actorUserId)
                    .actorNickname(actorNickname)
                    .resourceType("item")
                    .resourceId(instance.getItemId())
                    .payload(payload)
                    .occurredAt(result.getTriggeredAt())
                    .build());
        }
        if (!afterNodes.isEmpty() && afterNodes.stream().allMatch(node -> Boolean.TRUE.equals(node.getCompleted()))
                && !beforeNodes.stream().allMatch(node -> Boolean.TRUE.equals(node.getCompleted()))) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("project", DomainEventPayloads.projectRef(project.getId(), project.getTitle(), project.getCoverFileId()));
            payload.put("item", DomainEventPayloads.itemRef(instance.getItemId(), item != null ? item.getTitle() : null));
            payload.put("completedAt", result.getTriggeredAt().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
            domainEventBus.publish(DomainEvent.builder()
                    .orgId(project.getOrgId())
                    .eventType(WebhookEventCatalog.ITEM_COMPLETED)
                    .actorId(actorUserId)
                    .actorNickname(actorNickname)
                    .resourceType("item")
                    .resourceId(instance.getItemId())
                    .payload(payload)
                    .occurredAt(result.getTriggeredAt())
                    .build());
        }
    }

    private static long nextRevision(TaskInstance instance) {
        return (instance.getRevision() != null ? instance.getRevision() : 0L) + 1L;
    }

    private String resolveNickname(Long userId) {
        if (userId == null) {
            return null;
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

    private Project getAndValidateProject(TaskInstance instance, ItemTaskFlow flow, Long orgId, Long validatedUserId) {
        Project project = projectMapper.selectById(instance.getProjectId());
        if (project == null || project.getResourceStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务实例不存在");
        }
        if (!project.getOrgId().equals(orgId)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权操作该任务");
        }
        Item item = itemMapper.selectById(instance.getItemId());
        if (item == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "项目不存在");
        }
        if (item.getDeletedAt() != null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "项目已删除，不可操作任务");
        }
        if (validatedUserId != null) {
            organizationMembershipService.requireEnabledMember(validatedUserId, orgId);
            if (instance.getDeletedAt() != null || project.getDeletedAt() != null
                    || !instance.getProjectId().equals(item.getProjectId())) {
                throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "任务归属不一致，不可操作");
            }
            requireTaskStructure(instance, flow);
        }
        return project;
    }

    private void requireTaskStructure(TaskInstance instance, ItemTaskFlow flow) {
        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        if (node == null || node.getDeletedAt() != null
                || !instance.getItemId().equals(node.getItemId())
                || !instance.getProjectId().equals(node.getProjectId())
                || !instance.getTaskFlowId().equals(node.getItemTaskFlowId())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "任务归属不一致，不可操作");
        }
        if (flow.getDeletedAt() != null || !instance.getTaskFlowId().equals(flow.getId())
                || !instance.getItemId().equals(flow.getItemId())
                || !instance.getProjectId().equals(flow.getProjectId())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "任务归属不一致，不可操作");
        }
    }
}
