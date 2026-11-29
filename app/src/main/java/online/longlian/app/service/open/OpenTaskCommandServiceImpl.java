package online.longlian.app.service.open;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.app.taskinstance.TaskClaimResultBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceAbandonParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceOperateParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceSubmitParamsBO;
import online.longlian.app.pojo.bo.open.OpenTaskAbandonParamsBO;
import online.longlian.app.pojo.bo.open.OpenTaskClaimParamsBO;
import online.longlian.app.pojo.bo.open.OpenTaskClaimResultBO;
import online.longlian.app.pojo.bo.open.OpenTaskSubmitParamsBO;
import online.longlian.app.pojo.bo.open.OpenTaskSubmitResultBO;
import online.longlian.app.service.app.taskinstance.TaskInstanceReadSupport;
import online.longlian.app.service.app.taskinstance.TaskInstanceService;
import org.springframework.stereotype.Service;

/**
 * 开放面任务流转（/open/v1/tasks/{instanceId}/claim|abandon|submit）。
 * 归属校验与版本号回查统一由任务域 {@link TaskInstanceReadSupport} 提供，
 * 状态机流转完全委托 {@link TaskInstanceService}。
 */
@Service
@RequiredArgsConstructor
public class OpenTaskCommandServiceImpl implements OpenTaskCommandService {

    private final TaskInstanceService taskInstanceService;
    private final TaskInstanceReadSupport taskInstanceReadSupport;

    @Override
    public OpenTaskClaimResultBO claimTask(OpenTaskClaimParamsBO params) {
        taskInstanceReadSupport.requireOrgVisibleInstance(params.instanceId(), params.orgId());
        TaskClaimResultBO result = taskInstanceService.claimTask(
                TaskInstanceOperateParamsBO.builder()
                        .instanceId(params.instanceId())
                        .userId(params.userId())
                        .orgId(params.orgId())
                        .build());
        return new OpenTaskClaimResultBO(result.isAutoJoinedProject());
    }

    @Override
    public void abandonTask(OpenTaskAbandonParamsBO params) {
        taskInstanceReadSupport.requireOrgVisibleInstance(params.instanceId(), params.orgId());
        taskInstanceService.abandonTask(
                TaskInstanceAbandonParamsBO.builder()
                        .instanceId(params.instanceId())
                        .userId(params.userId())
                        .orgId(params.orgId())
                        .expectedRevision(params.expectedRevision().toString())
                        .build());
    }

    @Override
    public OpenTaskSubmitResultBO submitTask(OpenTaskSubmitParamsBO params) {
        taskInstanceReadSupport.requireOrgVisibleInstance(params.instanceId(), params.orgId());
        taskInstanceService.submitTask(
                TaskInstanceSubmitParamsBO.builder()
                        .instanceId(params.instanceId())
                        .userId(params.userId())
                        .orgId(params.orgId())
                        .values(params.values())
                        .build());
        int versionNo = taskInstanceReadSupport.requireLatestSubmissionVersionNoForUpdate(params.instanceId());
        return new OpenTaskSubmitResultBO(versionNo);
    }
}
