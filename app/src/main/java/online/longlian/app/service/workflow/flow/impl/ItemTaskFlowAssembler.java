package online.longlian.app.service.workflow.flow.impl;

import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.BaseTaskMapper;
import online.longlian.app.pojo.entity.BaseTask;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.bo.workflow.flow.ItemTaskNodeResultBO;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import org.springframework.stereotype.Component;

import online.longlian.common.enumeration.TaskInstanceStatus;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class ItemTaskFlowAssembler {

    private final BaseTaskMapper baseTaskMapper;
    private final TaskFormService taskFormService;

    public List<ItemTaskNodeResultBO> assembleNodes(List<ItemTaskNode> nodes, List<TaskInstance> instances,
                                               Set<Long> submittedInstanceIds) {
        if (nodes.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Long, TaskInstance> instanceMap = instances.stream()
                .collect(Collectors.toMap(TaskInstance::getItemTaskNodeId, Function.identity(), (a, b) -> a));

        List<Long> baseTaskIds = nodes.stream().map(ItemTaskNode::getBaseTaskId).distinct().toList();
        Map<Long, BaseTask> baseTaskMap = baseTaskMapper.selectBatchIds(baseTaskIds).stream()
                .collect(Collectors.toMap(BaseTask::getId, Function.identity()));

        return nodes.stream()
                .map(node -> {
                    BaseTask baseTask = baseTaskMap.get(node.getBaseTaskId());

                    ItemTaskNodeResultBO.ItemTaskNodeResultBOBuilder builder = ItemTaskNodeResultBO.builder()
                            .id(node.getId())
                            .baseTaskId(node.getBaseTaskId())
                            .name(node.getName())
                            .baseTaskIcon(baseTask != null ? baseTask.getIcon() : null)
                            .submitFields(taskFormService.parseFields(node.getMetaSchema()))
                            .sort(node.getSort())
                            .parallelSort(node.getParallelSort());

                    TaskInstance instance = instanceMap.get(node.getId());
                    if (instance != null) {
                        boolean submitted = submittedInstanceIds.contains(instance.getId());
                        builder.taskInstanceId(instance.getId())
                                .taskStatus(instance.getStatus())
                                .revision(instance.getRevision() == null ? "0" : instance.getRevision().toString())
                                .removable(instance.getStatus() == TaskInstanceStatus.PENDING
                                        && instance.getAssigneeId() == null
                                        && !submitted);
                    } else {
                        builder.removable(false);
                    }
                    return builder.build();
                })
                .toList();
    }
}
