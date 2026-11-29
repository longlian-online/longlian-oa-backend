package online.longlian.app.service.app.taskinstance.impl;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceOperateParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceSubmitParamsBO;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.service.audit.UserOperationLogService;
import online.longlian.common.enumeration.UserOperationType;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;

/**
 * 任务实例草稿暂存与草稿正式提交处理。
 */
@Component
@RequiredArgsConstructor
public class TaskInstanceDraftHandler {

    private final TaskInstanceQueryHandler queryHandler;
    private final TaskInstanceMutationSupport mutationSupport;
    private final TaskInstanceCommandHandler commandHandler;
    private final UserOperationLogService operationLogService;

    public Map<String, Object> getTaskDraft(TaskInstanceOperateParamsBO params) {
        TaskInstance instance = queryHandler.requireVisibleInstance(params.getInstanceId(), params.getOrgId());
        if (!Objects.equals(instance.getAssigneeId(), params.getUserId())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "仅接取人可查看暂存");
        }
        return commandHandler.readDraftValues(instance);
    }

    public Long saveTaskDraft(TaskInstanceSubmitParamsBO params) {
        return mutationSupport.mutateTask(params.getInstanceId(), params.getOrgId(), params.getUserId(),
                (instance, project) -> commandHandler.saveDraft(
                        instance, params.getUserId(), params.getOrgId(), params.getValues()));
    }

    public void submitTaskDraft(TaskInstanceOperateParamsBO params) {
        mutationSupport.submitAndRecord(params.getInstanceId(), params.getOrgId(),
                params.getUserId(), params.getUserId(),
                (instance, project) -> commandHandler.submitDraft(instance, params.getUserId(), params.getOrgId()),
                (instance, result) -> operationLogService.log(params.getUserId(), instance.getProjectId(),
                        instance.getItemId(), UserOperationType.TASK_SUBMIT, params));
    }
}
