package online.longlian.app.pojo.bo.workflow.item;

import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.common.enumeration.TaskInstanceStatus;

import java.util.List;

public record ItemCreatedNodeResultBO(
        Long taskInstanceId,
        Long baseTaskId,
        String name,
        List<TaskFormFieldBO> submitFields,
        Integer sort,
        Integer parallelSort,
        TaskInstanceStatus taskStatus,
        Long revision) {
}
