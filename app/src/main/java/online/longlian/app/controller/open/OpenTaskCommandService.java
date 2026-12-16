package online.longlian.app.controller.open;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.workflow.task.TaskClaimResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceAbandonParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceOperateParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceSubmitParamsBO;
import online.longlian.app.pojo.vo.open.OpenTaskClaimVO;
import online.longlian.app.pojo.vo.open.OpenTaskSubmitVO;
import online.longlian.app.service.workflow.task.TaskInstanceReadSupport;
import online.longlian.app.service.workflow.task.TaskInstanceService;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 开放面任务流转（/open/v1/tasks/{instanceId}/claim|abandon|submit）。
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
        int versionNo = taskInstanceReadSupport.requireLatestSubmissionVersionNoForUpdate(instanceId);
        OpenTaskSubmitVO vo = new OpenTaskSubmitVO();
        vo.setVersionNo(versionNo);
        return vo;
    }
}
