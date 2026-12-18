package online.longlian.app.service.workflow.flow;

import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.BaseTaskMapper;
import online.longlian.app.pojo.entity.BaseTask;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.infra.event.DomainEventPayloads;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.workflow.flow.ItemTaskNodeResultBO;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.app.service.workflow.task.stage.SlotLabels;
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
class ItemTaskFlowAssembler {

    private final BaseTaskMapper baseTaskMapper;
    private final TaskFormService taskFormService;

    public List<ItemTaskNodeResultBO> assembleNodes(List<ItemTaskNode> nodes, List<TaskInstance> instances,
                                                    Set<Long> submittedInstanceIds) {
        return assembleNodes(nodes, instances, submittedInstanceIds, Map.of());
    }

    public List<ItemTaskNodeResultBO> assembleNodes(List<ItemTaskNode> nodes, List<TaskInstance> instances,
                                                    Set<Long> submittedInstanceIds,
                                                    Map<Long, UserSummaryBO> assignees) {
        if (nodes.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Long, TaskInstance> instanceMap = instances.stream()
                .collect(Collectors.toMap(TaskInstance::getItemTaskNodeId, Function.identity(), (a, b) -> a));

        List<Long> baseTaskIds = nodes.stream().map(ItemTaskNode::getBaseTaskId).distinct().toList();
        Map<Long, BaseTask> baseTaskMap = baseTaskMapper.selectBatchIds(baseTaskIds).stream()
                .collect(Collectors.toMap(BaseTask::getId, Function.identity()));
        List<ItemStageNodeStatusBO> stageNodes = nodes.stream()
                .map(n -> new ItemStageNodeStatusBO(
                        n.getItemId(), n.getId(), n.getName(), n.getSort(), n.getParallelSort(), false))
                .toList();

        return nodes.stream()
                .map(node -> {
                    BaseTask baseTask = baseTaskMap.get(node.getBaseTaskId());
                    SlotLabels.Position slot = SlotLabels.of(node.getId(), stageNodes);

                    ItemTaskNodeResultBO.ItemTaskNodeResultBOBuilder builder = ItemTaskNodeResultBO.builder()
                            .id(node.getId())
                            .baseTaskId(node.getBaseTaskId())
                            .name(node.getName())
                            .baseTaskIcon(baseTask != null ? baseTask.getIcon() : null)
                            .submitFields(taskFormService.parseFields(node.getMetaSchema()))
                            .sort(node.getSort())
                            .parallelSort(node.getParallelSort())
                            .slotIndex(slot.slotIndex())
                            .slotTotal(slot.slotTotal())
                            .serialStep(slot.serialStep());

                    TaskInstance instance = instanceMap.get(node.getId());
                    if (instance != null) {
                        boolean submitted = submittedInstanceIds.contains(instance.getId());
                        UserSummaryBO assignee = instance.getAssigneeId() == null ? null
                                : assignees.get(instance.getAssigneeId());
                        builder.taskInstanceId(instance.getId())
                                .taskStatus(instance.getStatus())
                                .revision(instance.getRevision() == null ? "0" : instance.getRevision().toString())
                                .removable(instance.getStatus() == TaskInstanceStatus.PENDING
                                        && instance.getAssigneeId() == null
                                        && !submitted)
                                .assigneeId(instance.getAssigneeId())
                                .assigneeNickname(assignee == null ? null
                                        : DomainEventPayloads.normalizeNickname(assignee.nickname()))
                                .claimedAt(instance.getClaimedAt())
                                .completedAt(instance.getCompletedAt());
                    } else {
                        builder.removable(false);
                    }
                    return builder.build();
                })
                .toList();
    }
}
