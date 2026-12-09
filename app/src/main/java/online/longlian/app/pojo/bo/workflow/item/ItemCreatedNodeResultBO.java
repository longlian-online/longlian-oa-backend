package online.longlian.app.pojo.bo.workflow.item;

import online.longlian.common.enumeration.TaskInstanceStatus;

public record ItemCreatedNodeResultBO(
        Long taskInstanceId,
        Long baseTaskId,
        String name,
        Integer sort,
        Integer parallelSort,
        TaskInstanceStatus taskStatus,
        Long revision) {
}
