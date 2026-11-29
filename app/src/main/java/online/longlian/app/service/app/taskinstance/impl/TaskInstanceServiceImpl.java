package online.longlian.app.service.app.taskinstance.impl;
import online.longlian.app.service.app.taskstage.StageUnlockPolicy;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.ItemTaskFlowMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.app.projectworkshop.ProjectWorkshopAddParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.ItemStageNodeStatusBO;
import online.longlian.app.pojo.bo.app.notification.NotificationBatchCreateParamsBO;
import online.longlian.app.pojo.bo.app.notification.NotificationCreateBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceSubmitResultBO;
import online.longlian.app.pojo.bo.app.projectworkshop.ProjectWorkshopAddResultBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskClaimResultBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceDetailParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceListParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceOperateParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceAbandonParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceAssignParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceRejectParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceRejectResultBO;
import online.longlian.app.pojo.bo.app.project.ProjectAttachmentDownloadResultBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskAttachmentDownloadParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskSubmissionVersionsParamsBO;

import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceSubmitParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceProxySubmitParamsBO;

import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.ItemTaskFlow;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.pojo.bo.app.taskinstance.ItemTaskInstanceResultBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceDetailResultBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskSubmissionVersionResultBO;

import online.longlian.app.service.app.project.PlanningAccessPolicy;
import online.longlian.app.service.app.project.ProjectService;
import online.longlian.app.service.app.notification.InboxNotificationService;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.ItemStatus;
import online.longlian.common.enumeration.TaskInstanceStatus;
import online.longlian.app.service.app.taskinstance.TaskInstanceService;
import online.longlian.app.service.audit.UserOperationLogService;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.UserOperationType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TaskInstanceServiceImpl implements TaskInstanceService {

    private static final DateTimeFormatter SUBMITTED_AT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final TaskInstanceMapper taskInstanceMapper;
    private final TaskSubmissionMapper taskSubmissionMapper;
    private final ItemMapper itemMapper;
    private final ProjectMapper projectMapper;
    private final ItemTaskNodeMapper itemTaskNodeMapper;
    private final TaskInstanceAssembler taskInstanceAssembler;
    private final TaskInstanceCommandHandler taskInstanceCommandHandler;
    private final UserOperationLogService operationLogService;
    private final ItemTaskFlowMapper itemTaskFlowMapper;
    private final OrganizationMembershipService organizationMembershipService;
    private final PlanningAccessPolicy planningAccessPolicy;
    private final PlatformTransactionManager transactionManager;
    private final ProjectService projectService;
    private final InboxNotificationService inboxNotificationService;
    private final Clock clock;

    @Override
    public List<ItemTaskInstanceResultBO> listItemTaskInstances(TaskInstanceListParamsBO params) {
        Item item = itemMapper.selectById(params.getItemId());
        if (item == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "项目不存在");
        }

        Project project = projectMapper.selectById(item.getProjectId());
        if (project == null || !project.getOrgId().equals(params.getOrgId())
                || project.getResourceStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "项目不存在");
        }

        List<TaskInstance> instances = taskInstanceMapper.selectList(
                new LambdaQueryWrapper<TaskInstance>()
                        .eq(TaskInstance::getItemId, params.getItemId())
                        .orderByAsc(TaskInstance::getCreatedAt));

        if (instances.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> nodeIds = instances.stream().map(TaskInstance::getItemTaskNodeId).distinct().toList();
        List<ItemTaskNode> nodes = itemTaskNodeMapper.selectBatchIds(nodeIds);
        Map<Long, ItemTaskNode> nodeMap = nodes.stream()
                .collect(Collectors.toMap(ItemTaskNode::getId, Function.identity()));

        return taskInstanceAssembler.assembleInstances(instances, nodeMap);
    }

    @Override
    public TaskClaimResultBO claimTask(TaskInstanceOperateParamsBO params) {
        return mutateTask(params.getInstanceId(), params.getOrgId(), null, (instance, project) -> {
            taskInstanceCommandHandler.validateClaimable(instance);
            // 先确认企划成员关系再锁 task_instance，与 removeFromWorkshop 的加锁顺序保持一致，避免 AB-BA 死锁。
            ProjectWorkshopAddResultBO membership = projectService.addToWorkshop(
                    ProjectWorkshopAddParamsBO.builder()
                            .projectId(instance.getProjectId())
                            .userId(params.getUserId())
                            .orgId(params.getOrgId())
                            .build());
            taskInstanceCommandHandler.claim(instance, params.getUserId());
            operationLogService.log(params.getUserId(), instance.getProjectId(),
                    instance.getItemId(), UserOperationType.TASK_CLAIM, params);
            return new TaskClaimResultBO(membership.isAdded());
        });
    }

    @Override
    public TaskClaimResultBO assignTask(TaskInstanceAssignParamsBO params) {
        return mutateTask(params.getInstanceId(), params.getOrgId(), params.getUserId(), (instance, project) -> {
            if (!managesPlanning(project, params.getUserId())) {
                throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "仅企划负责人可分配任务");
            }
            organizationMembershipService.requireAssignableMember(params.getAssigneeId(), params.getOrgId());
            taskInstanceCommandHandler.validateAssignable(instance, params.getExpectedRevision());
            // 先确认企划成员关系再锁 task_instance，与 removeFromWorkshop 的加锁顺序保持一致，避免 AB-BA 死锁。
            ProjectWorkshopAddResultBO membership = projectService.addToWorkshop(ProjectWorkshopAddParamsBO.builder()
                    .projectId(instance.getProjectId())
                    .userId(params.getAssigneeId())
                    .orgId(params.getOrgId())
                    .build());
            taskInstanceCommandHandler.assign(instance, params.getAssigneeId(), params.getExpectedRevision());
            LocalDateTime assignedAt = LocalDateTime.now(clock);
            inboxNotificationService.createBatch(new NotificationBatchCreateParamsBO(project.getOrgId(),
                    List.of(new NotificationCreateBO(params.getAssigneeId(), InboxNotificationKind.TASK_ASSIGNED,
                            instance.getId(), IdWorker.getId(), assignedAt))));
            logOwnerOperation(instance, params.getUserId(), params.getExpectedRevision(), null,
                    UserOperationType.TASK_ASSIGN, "OWNER_ASSIGN", params.getAssigneeId());
            return new TaskClaimResultBO(membership.isAdded());
        });
    }

    @Override
    public void abandonTask(TaskInstanceAbandonParamsBO params) {
        mutateTask(params.getInstanceId(), params.getOrgId(), params.getUserId(), (instance, project) -> {
            boolean projectCreator = managesPlanning(project, params.getUserId());
            taskInstanceCommandHandler.abandon(instance, params.getUserId(), projectCreator,
                    params.getExpectedRevision());
            taskInstanceCommandHandler.discardDraft(instance);
            if (projectCreator && !params.getUserId().equals(instance.getAssigneeId())) {
                logOwnerOperation(instance, params.getUserId(), params.getExpectedRevision(), null,
                        UserOperationType.TASK_ABANDON, "OWNER_CANCEL");
            } else {
                operationLogService.log(params.getUserId(), instance.getProjectId(),
                        instance.getItemId(), UserOperationType.TASK_ABANDON, params);
            }
            return null;
        });
    }

    @Override
    public void submitTask(TaskInstanceSubmitParamsBO params) {
        submitAndRecord(params.getInstanceId(), params.getOrgId(), null, params.getUserId(),
                (instance, project) -> taskInstanceCommandHandler.submit(
                        instance, params.getUserId(), params.getOrgId(), params.getValues()),
                (instance, result) -> operationLogService.log(params.getUserId(), instance.getProjectId(),
                        instance.getItemId(), UserOperationType.TASK_SUBMIT, params));
    }

    @Override
    public Map<String, Object> getTaskDraft(TaskInstanceOperateParamsBO params) {
        TaskInstance instance = requireVisibleInstance(params.getInstanceId(), params.getOrgId());
        if (!java.util.Objects.equals(instance.getAssigneeId(), params.getUserId())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "仅接取人可查看暂存");
        }
        return taskInstanceCommandHandler.readDraftValues(instance);
    }

    @Override
    public Long saveTaskDraft(TaskInstanceSubmitParamsBO params) {
        return mutateTask(params.getInstanceId(), params.getOrgId(), params.getUserId(), (instance, project) ->
                taskInstanceCommandHandler.saveDraft(instance, params.getUserId(), params.getOrgId(), params.getValues()));
    }

    @Override
    public void submitTaskDraft(TaskInstanceOperateParamsBO params) {
        submitAndRecord(params.getInstanceId(), params.getOrgId(), params.getUserId(), params.getUserId(),
                (instance, project) -> taskInstanceCommandHandler.submitDraft(
                        instance, params.getUserId(), params.getOrgId()),
                (instance, result) -> operationLogService.log(params.getUserId(), instance.getProjectId(),
                        instance.getItemId(), UserOperationType.TASK_SUBMIT, params));
    }

    @Override
    public void proxySubmitTask(TaskInstanceProxySubmitParamsBO params) {
        submitAndRecord(params.getInstanceId(), params.getOrgId(), params.getUserId(), params.getAssigneeId(),
                (instance, project) -> {
                    if (!managesPlanning(project, params.getUserId())) {
                        throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "仅企划负责人可代提交");
                    }
                    organizationMembershipService.requireAssignableMember(params.getAssigneeId(), params.getOrgId());
                    return taskInstanceCommandHandler.proxySubmit(
                            instance, params.getAssigneeId(), params.getOrgId(), params.getUserId(),
                            params.getValues(), params.getSubmittedAt(), params.getExpectedRevision());
                },
                (instance, result) -> {
                    Map<String, Object> audit = new LinkedHashMap<>();
                    audit.put("action", "PROXY_SUBMIT");
                    audit.put("instanceId", instance.getId());
                    audit.put("assigneeId", params.getAssigneeId());
                    audit.put("submittedAt", params.getSubmittedAt().format(SUBMITTED_AT_FORMAT));
                    audit.put("expectedRevision", params.getExpectedRevision());
                    audit.put("revision", Long.toString(instance.getRevision() + 1));
                    operationLogService.logSynchronously(params.getUserId(), instance.getProjectId(),
                            instance.getItemId(), UserOperationType.TASK_SUBMIT, audit);
                });
    }

    /**
     * 三种正式提交的共同流程：先完成各自的提交写入，再发进度通知并记录操作日志。
     * 直接提交、提交暂存和代提交只提供写入与审计方式。
     */
    private void submitAndRecord(Long instanceId, Long orgId, Long validatedUserId, Long notifiedUserId,
                                 BiFunction<TaskInstance, Project, TaskInstanceSubmitResultBO> submit,
                                 BiConsumer<TaskInstance, TaskInstanceSubmitResultBO> record) {
        mutateTask(instanceId, orgId, validatedUserId, (instance, project) -> {
            TaskInstanceSubmitResultBO result = submit.apply(instance, project);
            finishSubmission(instance, project, result, notifiedUserId);
            record.accept(instance, result);
            return null;
        });
    }

    private void finishSubmission(TaskInstance instance, Project project,
                                  TaskInstanceSubmitResultBO result, Long submitterId) {
        recordProgressNotifications(instance, project, result, submitterId);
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
                if (java.util.Objects.equals(target.getAssigneeId(), actorUserId)) {
                    continue;
                }
                notifications.add(new NotificationCreateBO(target.getAssigneeId(), InboxNotificationKind.TASK_READY,
                        target.getId(), result.getSubmissionId(), result.getTriggeredAt()));
            }
        }
        if (!afterNodes.isEmpty() && afterNodes.stream().allMatch(node -> Boolean.TRUE.equals(node.getCompleted()))
                && !beforeNodes.stream().allMatch(node -> Boolean.TRUE.equals(node.getCompleted()))
                && !java.util.Objects.equals(project.getCreatorId(), actorUserId)) {
            notifications.add(new NotificationCreateBO(project.getCreatorId(), InboxNotificationKind.ITEM_COMPLETED,
                    instance.getItemId(), result.getSubmissionId(), result.getTriggeredAt()));
        }
        inboxNotificationService.createBatch(new NotificationBatchCreateParamsBO(project.getOrgId(), notifications));
    }

    @Override
    public void resetTask(TaskInstanceOperateParamsBO params) {
        mutateTask(params.getInstanceId(), params.getOrgId(), null, (instance, project) -> {
            taskInstanceCommandHandler.reset(instance, params.getUserId());
            reopenCompletedItem(instance.getItemId());
            operationLogService.log(params.getUserId(), instance.getProjectId(),
                    instance.getItemId(), UserOperationType.TASK_RESET, params);
            return null;
        });
    }

    @Override
    public void rejectTask(TaskInstanceRejectParamsBO params) {
        mutateTask(params.getInstanceId(), params.getOrgId(), params.getUserId(), (instance, project) -> {
            boolean projectCreator = managesPlanning(project, params.getUserId());
            TaskInstanceRejectResultBO result = taskInstanceCommandHandler.reject(instance, params.getUserId(),
                    projectCreator, params.getExpectedRevision(), params.getReviewComment());
            reopenCompletedItem(instance.getItemId());
            if (instance.getAssigneeId() != null) {
                inboxNotificationService.createBatch(new NotificationBatchCreateParamsBO(project.getOrgId(),
                        List.of(new NotificationCreateBO(instance.getAssigneeId(), InboxNotificationKind.TASK_REJECTED,
                                result.getSubmissionId(), result.getSubmissionId(), result.getTriggeredAt()))));
            }
            if (projectCreator) {
                logOwnerOperation(instance, params.getUserId(), params.getExpectedRevision(), params.getReviewComment(),
                        UserOperationType.TASK_REJECT, "OWNER_REJECT");
            } else {
                operationLogService.log(params.getUserId(), instance.getProjectId(),
                        instance.getItemId(), UserOperationType.TASK_REJECT, params);
            }
            return null;
        });
    }

    private void logOwnerOperation(TaskInstance instance, Long userId, String expectedRevision, String reviewComment,
                                   UserOperationType type, String action) {
        logOwnerOperation(instance, userId, expectedRevision, reviewComment, type, action, null);
    }

    private void logOwnerOperation(TaskInstance instance, Long userId, String expectedRevision, String reviewComment,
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

    /**
     * 每个 item 的任务流唯一；先锁任务流行，避免阻塞项目本身的普通字段更新。
     * 锁随事务结束释放；排队期间目标版本发生变化的请求不作用于新一轮接取或提交。
     */
    /** 创建者，或本组织启用中的组织所有者、组织管理员。不改变企划创建者。 */
    private boolean managesPlanning(Project project, Long userId) {
        return planningAccessPolicy.isManager(project, userId);
    }

    /** 已完成项目下的任务被重置或打回后，项目不再满足全部完成，回到进行中。 */
    private void reopenCompletedItem(Long itemId) {
        itemMapper.update(null, new LambdaUpdateWrapper<Item>()
                .eq(Item::getId, itemId)
                .eq(Item::getStatus, ItemStatus.COMPLETED)
                .set(Item::getStatus, ItemStatus.IN_PROGRESS)
                .set(Item::getCompletedAt, null)
                .set(Item::getUpdatedAt, LocalDateTime.now(clock)));
    }

    private <T> T mutateTask(Long instanceId, Long orgId, Long validatedUserId,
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
            if (!java.util.Objects.equals(locator.getItemId(), instance.getItemId())
                    || !java.util.Objects.equals(locator.getRevision(), instance.getRevision())) {
                throw new AppException(ResultCode.OPERATION_FAIL, "任务状态或归属已变更，请刷新后重试");
            }
            Project project = getAndValidateProject(instance, flow, orgId, validatedUserId);
            return mutation.apply(instance, project);
        });
    }

    @Override
    public TaskInstanceDetailResultBO getTaskInstanceDetail(TaskInstanceDetailParamsBO params) {
        TaskInstance instance = requireVisibleInstance(params.getInstanceId(), params.getOrgId());

        TaskSubmission submission = taskSubmissionMapper.selectOne(
                new LambdaQueryWrapper<TaskSubmission>()
                        .eq(TaskSubmission::getTaskInstanceId, params.getInstanceId())
                        .eq(TaskSubmission::getStatus, online.longlian.common.enumeration.TaskSubmissionStatus.SUBMITTED)
                        .orderByDesc(TaskSubmission::getCreatedAt)
                        .last("LIMIT 1"));

        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        if (node == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务节点不存在");
        }
        TaskInstanceDetailResultBO detail = taskInstanceAssembler.assembleDetail(
                instance, node, submission, params.getOrgId());
        if (params.getUserId() != null && java.util.Objects.equals(instance.getAssigneeId(), params.getUserId())) {
            detail.setDraft(taskInstanceAssembler.assembleDraft(node, instance, params.getOrgId()));
        }
        return detail;
    }

    @Override
    public ProjectAttachmentDownloadResultBO getTaskAttachmentDownload(TaskAttachmentDownloadParamsBO params) {
        TaskInstance instance = requireVisibleInstance(params.getInstanceId(), params.getOrgId());
        return taskInstanceAssembler.downloadAttachment(instance.getId(), params.getOrgId(), params.getFileId());
    }

    @Override
    public List<TaskSubmissionVersionResultBO> listSubmissionVersions(TaskSubmissionVersionsParamsBO params) {
        TaskInstance instance = requireVisibleInstance(params.getInstanceId(), params.getOrgId());

        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        if (node == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务节点不存在");
        }

        List<TaskSubmission> submissions = taskSubmissionMapper.selectList(
                new LambdaQueryWrapper<TaskSubmission>()
                        .eq(TaskSubmission::getTaskInstanceId, params.getInstanceId())
                        .orderByDesc(TaskSubmission::getVersionNo));

        return taskInstanceAssembler.assembleSubmissionVersions(instance, node, submissions, params.getOrgId());
    }

    private TaskInstance requireVisibleInstance(Long instanceId, Long orgId) {
        TaskInstance instance = taskInstanceMapper.selectById(instanceId);
        if (instance == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务实例不存在");
        }
        Item item = itemMapper.selectById(instance.getItemId());
        Project project = item != null ? projectMapper.selectById(item.getProjectId()) : null;
        if (project == null || !project.getOrgId().equals(orgId)
                || project.getResourceStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务实例不存在");
        }
        return instance;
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
