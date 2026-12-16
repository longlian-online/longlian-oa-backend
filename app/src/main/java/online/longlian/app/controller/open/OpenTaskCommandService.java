package online.longlian.app.controller.open;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.workflow.task.TaskClaimResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceAbandonParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceAssignParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceOperateParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceProxySubmitParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceRejectParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceSubmitParamsBO;
import online.longlian.app.pojo.vo.open.OpenTaskClaimVO;
import online.longlian.app.pojo.vo.open.OpenTaskSubmitVO;
import online.longlian.app.service.workflow.task.TaskInstanceReadSupport;
import online.longlian.app.service.workflow.task.TaskInstanceService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 开放面任务流转（/open/v1/tasks/{instanceId}/...）。
 * 归属校验与版本号回查统一由任务域 {@link TaskInstanceReadSupport} 提供，
 * 状态机流转完全委托 {@link TaskInstanceService}。
 */
@Service
@RequiredArgsConstructor
public class OpenTaskCommandService {

    private final TaskInstanceService taskInstanceService;
    private final TaskInstanceReadSupport taskInstanceReadSupport;

    public OpenTaskClaimVO claimTask(Long instanceId, Long userId, Long orgId) {
        taskInstanceReadSupport.requireOrgVisibleInstance(instanceId, orgId);
        TaskClaimResultBO result = taskInstanceService.claimTask(
                TaskInstanceOperateParamsBO.builder()
                        .instanceId(instanceId)
                        .userId(userId)
                        .orgId(orgId)
                        .build());
        OpenTaskClaimVO vo = new OpenTaskClaimVO();
        vo.setAutoJoinedProject(result.isAutoJoinedProject());
        return vo;
    }

    public OpenTaskClaimVO assignTask(Long instanceId, Long userId, Long orgId,
                                      Long assigneeId, Long expectedRevision) {
        taskInstanceReadSupport.requireOrgVisibleInstance(instanceId, orgId);
        TaskClaimResultBO result = taskInstanceService.assignTask(
                TaskInstanceAssignParamsBO.builder()
                        .instanceId(instanceId)
                        .userId(userId)
                        .orgId(orgId)
                        .assigneeId(assigneeId)
                        .allowAdminOverride(false)
                        .expectedRevision(expectedRevision.toString())
                        .build());
        OpenTaskClaimVO vo = new OpenTaskClaimVO();
        vo.setAutoJoinedProject(result.isAutoJoinedProject());
        return vo;
    }

    public void abandonTask(Long instanceId, Long userId, Long orgId, Long expectedRevision) {
        taskInstanceReadSupport.requireOrgVisibleInstance(instanceId, orgId);
        taskInstanceService.abandonTask(
                TaskInstanceAbandonParamsBO.builder()
                        .instanceId(instanceId)
                        .userId(userId)
                        .orgId(orgId)
                        .allowAdminOverride(false)
                        .expectedRevision(expectedRevision.toString())
                        .build());
    }

    public void rejectTask(Long instanceId, Long userId, Long orgId,
                           Long expectedRevision, String reviewComment) {
        taskInstanceReadSupport.requireOrgVisibleInstance(instanceId, orgId);
        taskInstanceService.rejectTask(
                TaskInstanceRejectParamsBO.builder()
                        .instanceId(instanceId)
                        .userId(userId)
                        .orgId(orgId)
                        .allowAdminOverride(false)
                        .expectedRevision(expectedRevision.toString())
                        .reviewComment(reviewComment)
                        .build());
    }

    public void resetTask(Long instanceId, Long userId, Long orgId, Long expectedRevision) {
        taskInstanceReadSupport.requireOrgVisibleInstance(instanceId, orgId);
        taskInstanceService.resetTask(
                TaskInstanceOperateParamsBO.builder()
                        .instanceId(instanceId)
                        .userId(userId)
                        .orgId(orgId)
                        .expectedRevision(expectedRevision == null ? null : expectedRevision.toString())
                        .build());
    }

    public OpenTaskSubmitVO submitTask(Long instanceId, Long userId, Long orgId, Map<String, Object> values) {
        return submitTask(instanceId, userId, orgId, values, null);
    }

    public OpenTaskSubmitVO submitTask(Long instanceId, Long userId, Long orgId,
                                       Map<String, Object> values, String handoverNote) {
        taskInstanceReadSupport.requireOrgVisibleInstance(instanceId, orgId);
        taskInstanceService.submitTask(
                TaskInstanceSubmitParamsBO.builder()
                        .instanceId(instanceId)
                        .userId(userId)
                        .orgId(orgId)
                        .values(values)
                        .handoverNote(handoverNote)
                        .build());
        return latestVersionVO(instanceId);
    }

    public OpenTaskSubmitVO proxySubmitTask(Long instanceId, Long userId, Long orgId,
                                            Long assigneeId, LocalDateTime submittedAt,
                                            Long expectedRevision, Map<String, Object> values,
                                            String handoverNote) {
        taskInstanceReadSupport.requireOrgVisibleInstance(instanceId, orgId);
        taskInstanceService.proxySubmitTask(
                TaskInstanceProxySubmitParamsBO.builder()
                        .instanceId(instanceId)
                        .userId(userId)
                        .orgId(orgId)
                        .assigneeId(assigneeId)
                        .allowAdminOverride(false)
                        .submittedAt(submittedAt)
                        .expectedRevision(expectedRevision.toString())
                        .values(values)
                        .handoverNote(handoverNote)
                        .build());
        return latestVersionVO(instanceId);
    }

    public void saveTaskDraft(Long instanceId, Long userId, Long orgId,
                              Map<String, Object> values, String handoverNote) {
        taskInstanceReadSupport.requireOrgVisibleInstance(instanceId, orgId);
        taskInstanceService.saveTaskDraft(
                TaskInstanceSubmitParamsBO.builder()
                        .instanceId(instanceId)
                        .userId(userId)
                        .orgId(orgId)
                        .values(values)
                        .handoverNote(handoverNote)
                        .build());
    }

    public OpenTaskSubmitVO submitTaskDraft(Long instanceId, Long userId, Long orgId) {
        taskInstanceReadSupport.requireOrgVisibleInstance(instanceId, orgId);
        taskInstanceService.submitTaskDraft(
                TaskInstanceOperateParamsBO.builder()
                        .instanceId(instanceId)
                        .userId(userId)
                        .orgId(orgId)
                        .build());
        return latestVersionVO(instanceId);
    }

    private OpenTaskSubmitVO latestVersionVO(Long instanceId) {
        int versionNo = taskInstanceReadSupport.requireLatestSubmissionVersionNoForUpdate(instanceId);
        OpenTaskSubmitVO vo = new OpenTaskSubmitVO();
        vo.setVersionNo(versionNo);
        return vo;
    }
}
