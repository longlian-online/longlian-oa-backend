package online.longlian.app.service.workflow.task;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.workflow.task.TaskDraftValuesResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceOperateParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceSubmitParamsBO;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.infra.audit.UserOperationLogService;
import online.longlian.common.enumeration.UserOperationType;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 任务实例草稿暂存与草稿正式提交处理。
 */
@Component
@RequiredArgsConstructor
class TaskInstanceDraftHandler {

    private final TaskInstanceQueryHandler queryHandler;
    private final TaskInstanceMutationSupport mutationSupport;
    private final TaskInstanceCommandHandler commandHandler;
    private final UserOperationLogService operationLogService;

    public TaskDraftValuesResultBO getTaskDraft(TaskInstanceOperateParamsBO params) {
        TaskInstance instance = queryHandler.requireVisibleInstance(params.getInstanceId(), params.getOrgId());
        if (!Objects.equals(instance.getAssigneeId(), params.getUserId())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "仅接取人可查看暂存");
        }
        return new TaskDraftValuesResultBO(commandHandler.readDraftValues(instance), instance.getDraftHandoverNote());
    }

    public Long saveTaskDraft(TaskInstanceSubmitParamsBO params) {
        return mutationSupport.mutateTask(params.getInstanceId(), params.getOrgId(), params.getUserId(),
                (instance, project) -> commandHandler.saveDraft(
                        instance, params.getUserId(), params.getOrgId(), params.getValues(), params.getHandoverNote()));
    }

    public void submitTaskDraft(TaskInstanceOperateParamsBO params) {
        mutationSupport.submitAndRecord(params.getInstanceId(), params.getOrgId(),
                params.getUserId(), params.getUserId(), false,
                (instance, project) -> commandHandler.submitDraft(instance, params.getUserId(), params.getOrgId()),
                (instance, result) -> operationLogService.log(params.getUserId(), instance.getProjectId(),
                        instance.getItemId(), UserOperationType.TASK_SUBMIT, params));
    }
}
