package online.longlian.app.service.workflow.task;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.notification.NotificationBatchCreateParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationCreateBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadResultBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopAddParamsBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopAddResultBO;
import online.longlian.app.pojo.bo.workflow.task.ItemTaskInstanceResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskAttachmentDownloadParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskClaimResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskDraftValuesResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskHandoverNoteResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceAbandonParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceAssignParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceListParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceOperateParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceProxySubmitParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceRejectParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceRejectResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceSubmitParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionsParamsBO;
import online.longlian.app.usecase.notification.InboxNotificationService;
import online.longlian.app.service.project.ProjectService;
import online.longlian.app.infra.audit.UserOperationLogService;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.UserOperationType;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 任务实例服务：将只读查询与草稿暂存分别委托给 QueryHandler / DraftHandler，自身聚焦状态机命令编排。
 */
@Service
@RequiredArgsConstructor
public class TaskInstanceService {

    private static final DateTimeFormatter SUBMITTED_AT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TaskInstanceQueryHandler queryHandler;
    private final TaskInstanceDraftHandler draftHandler;
    private final TaskInstanceMutationSupport mutationSupport;
    private final TaskInstanceCommandHandler taskInstanceCommandHandler;
    private final UserOperationLogService operationLogService;
    private final OrganizationMembershipService organizationMembershipService;
    private final ProjectService projectService;
    private final InboxNotificationService inboxNotificationService;
    private final Clock clock;

    public List<ItemTaskInstanceResultBO> listItemTaskInstances(TaskInstanceListParamsBO params) {
        return queryHandler.listItemTaskInstances(params);
    }

    public TaskClaimResultBO claimTask(TaskInstanceOperateParamsBO params) {
        return mutationSupport.mutateTask(params.getInstanceId(), params.getOrgId(), null, (instance, project) -> {
            taskInstanceCommandHandler.validateClaimable(instance);
            // 先确认企划成员关系再锁 task_instance，与 removeFromWorkshop 的加锁顺序保持一致，避免 AB-BA 死锁。
            ProjectWorkshopAddResultBO membership = projectService.addToWorkshop(
                    ProjectWorkshopAddParamsBO.builder()
                            .projectId(instance.getProjectId())
                            .userId(params.getUserId())
                            .orgId(params.getOrgId())
                            .build());
            taskInstanceCommandHandler.claim(instance, params.getUserId());
            mutationSupport.publishTaskClaimed(instance, project, params.getUserId());
            operationLogService.log(params.getUserId(), instance.getProjectId(),
                    instance.getItemId(), UserOperationType.TASK_CLAIM, params);
            return new TaskClaimResultBO(membership.isAdded());
        });
    }

    public TaskClaimResultBO assignTask(TaskInstanceAssignParamsBO params) {
        return mutationSupport.mutateTask(params.getInstanceId(), params.getOrgId(), params.getUserId(), (instance, project) -> {
            if (!mutationSupport.managesPlanning(project, params.getUserId(), params.isAllowAdminOverride())) {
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
            if (!Objects.equals(params.getUserId(), params.getAssigneeId())) {
                inboxNotificationService.createBatch(new NotificationBatchCreateParamsBO(project.getOrgId(),
                        params.getUserId(),
                        List.of(new NotificationCreateBO(params.getAssigneeId(), InboxNotificationKind.TASK_ASSIGNED,
                                instance.getId(), IdWorker.getId(), assignedAt))));
            }
            mutationSupport.logOwnerOperation(instance, params.getUserId(), params.getExpectedRevision(), null,
                    UserOperationType.TASK_ASSIGN, "OWNER_ASSIGN", params.getAssigneeId());
            return new TaskClaimResultBO(membership.isAdded());
        });
    }

    public void abandonTask(TaskInstanceAbandonParamsBO params) {
        mutationSupport.mutateTask(params.getInstanceId(), params.getOrgId(), params.getUserId(), (instance, project) -> {
            boolean projectCreator = mutationSupport.managesPlanning(
                    project, params.getUserId(), params.isAllowAdminOverride());
            Long previousAssigneeId = instance.getAssigneeId();
            taskInstanceCommandHandler.abandon(instance, params.getUserId(), projectCreator,
                    params.getExpectedRevision());
            taskInstanceCommandHandler.discardDraft(instance);
            mutationSupport.publishTaskAbandoned(instance, project, params.getUserId(), previousAssigneeId);
            if (projectCreator && !params.getUserId().equals(instance.getAssigneeId())) {
                mutationSupport.logOwnerOperation(instance, params.getUserId(), params.getExpectedRevision(), null,
                        UserOperationType.TASK_ABANDON, "OWNER_CANCEL");
            } else {
                operationLogService.log(params.getUserId(), instance.getProjectId(),
                        instance.getItemId(), UserOperationType.TASK_ABANDON, params);
            }
            return null;
        });
    }

    public void submitTask(TaskInstanceSubmitParamsBO params) {
        mutationSupport.submitAndRecord(params.getInstanceId(), params.getOrgId(), null, params.getUserId(), false,
                (instance, project) -> taskInstanceCommandHandler.submit(
                        instance, params.getUserId(), params.getOrgId(), params.getValues(), params.getHandoverNote()),
                (instance, result) -> operationLogService.log(params.getUserId(), instance.getProjectId(),
                        instance.getItemId(), UserOperationType.TASK_SUBMIT, params));
    }

    public TaskDraftValuesResultBO getTaskDraft(TaskInstanceOperateParamsBO params) {
        return draftHandler.getTaskDraft(params);
    }

    public Long saveTaskDraft(TaskInstanceSubmitParamsBO params) {
        return draftHandler.saveTaskDraft(params);
    }

    public void submitTaskDraft(TaskInstanceOperateParamsBO params) {
        draftHandler.submitTaskDraft(params);
    }

    public List<TaskHandoverNoteResultBO> listPreviousStageHandoverNotes(TaskInstanceOperateParamsBO params) {
        return queryHandler.listPreviousStageHandoverNotes(params);
    }

    public void proxySubmitTask(TaskInstanceProxySubmitParamsBO params) {
        mutationSupport.submitAndRecord(params.getInstanceId(), params.getOrgId(), params.getUserId(),
                params.getUserId(), true,
                (instance, project) -> {
                    if (!mutationSupport.managesPlanning(project, params.getUserId(), params.isAllowAdminOverride())) {
                        throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "仅企划负责人可代提交");
                    }
                    organizationMembershipService.requireAssignableMember(params.getAssigneeId(), params.getOrgId());
                    return taskInstanceCommandHandler.proxySubmit(
                            instance, params.getAssigneeId(), params.getOrgId(), params.getUserId(),
                            params.getValues(), params.getHandoverNote(),
                            params.getSubmittedAt(), params.getExpectedRevision());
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

    public void resetTask(TaskInstanceOperateParamsBO params) {
        mutationSupport.mutateTask(params.getInstanceId(), params.getOrgId(), null, (instance, project) -> {
            if (params.getExpectedRevision() == null) {
                taskInstanceCommandHandler.reset(instance, params.getUserId());
            } else {
                taskInstanceCommandHandler.reset(instance, params.getUserId(), params.getExpectedRevision());
            }
            mutationSupport.reopenCompletedItem(instance.getItemId());
            operationLogService.log(params.getUserId(), instance.getProjectId(),
                    instance.getItemId(), UserOperationType.TASK_RESET, params);
            return null;
        });
    }

    public void rejectTask(TaskInstanceRejectParamsBO params) {
        mutationSupport.mutateTask(params.getInstanceId(), params.getOrgId(), params.getUserId(), (instance, project) -> {
            boolean projectCreator = mutationSupport.managesPlanning(
                    project, params.getUserId(), params.isAllowAdminOverride());
            Long previousAssigneeId = instance.getAssigneeId();
            TaskInstanceRejectResultBO result = taskInstanceCommandHandler.reject(instance, params.getUserId(),
                    projectCreator, params.getExpectedRevision(), params.getReviewComment());
            mutationSupport.reopenCompletedItem(instance.getItemId());
            mutationSupport.publishTaskRejected(instance, project, params.getUserId(), previousAssigneeId,
                    result, params.getReviewComment());
            if (instance.getAssigneeId() != null && !Objects.equals(instance.getAssigneeId(), params.getUserId())) {
                inboxNotificationService.createBatch(new NotificationBatchCreateParamsBO(project.getOrgId(),
                        params.getUserId(),
                        List.of(new NotificationCreateBO(instance.getAssigneeId(), InboxNotificationKind.TASK_REJECTED,
                                result.getSubmissionId(), result.getSubmissionId(), result.getTriggeredAt()))));
            }
            if (projectCreator) {
                mutationSupport.logOwnerOperation(instance, params.getUserId(), params.getExpectedRevision(),
                        params.getReviewComment(), UserOperationType.TASK_REJECT, "OWNER_REJECT");
            } else {
                operationLogService.log(params.getUserId(), instance.getProjectId(),
                        instance.getItemId(), UserOperationType.TASK_REJECT, params);
            }
            return null;
        });
    }

    public TaskInstanceDetailResultBO getTaskInstanceDetail(TaskInstanceDetailParamsBO params) {
        return queryHandler.getTaskInstanceDetail(params);
    }

    public ProjectAttachmentDownloadResultBO getTaskAttachmentDownload(TaskAttachmentDownloadParamsBO params) {
        return queryHandler.getTaskAttachmentDownload(params);
    }

    public List<TaskSubmissionVersionResultBO> listSubmissionVersions(TaskSubmissionVersionsParamsBO params) {
        return queryHandler.listSubmissionVersions(params);
    }
}
