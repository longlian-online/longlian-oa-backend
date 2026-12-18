package online.longlian.app.pojo.bo.workflow.item;

import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.common.enumeration.TaskInstanceStatus;

import java.util.List;

public record ItemCreatedNodeResultBO(
        Long nodeId,
        Long taskInstanceId,
        Long baseTaskId,
        String name,
        List<TaskFormFieldBO> submitFields,
        Integer sort,
        Integer parallelSort,
        TaskInstanceStatus taskStatus,
        Long revision,
        Long assigneeId) {

    public ItemCreatedNodeResultBO(
            Long taskInstanceId,
            Long baseTaskId,
            String name,
            List<TaskFormFieldBO> submitFields,
            Integer sort,
            Integer parallelSort,
            TaskInstanceStatus taskStatus,
            Long revision) {
        this(null, taskInstanceId, baseTaskId, name, submitFields, sort, parallelSort, taskStatus, revision, null);
    }
}
