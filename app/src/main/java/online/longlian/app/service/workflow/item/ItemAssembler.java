package online.longlian.app.service.workflow.item;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.BaseTaskMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.pojo.entity.BaseTask;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.bo.workflow.item.ProjectItemListResultBO;
import online.longlian.app.pojo.bo.workflow.item.ProjectItemNodeResultBO;
import online.longlian.common.enumeration.ItemNodeState;
import online.longlian.common.enumeration.TaskInstanceStatus;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class ItemAssembler {

    private final ItemTaskNodeMapper itemTaskNodeMapper;
    private final TaskInstanceMapper taskInstanceMapper;
    private final BaseTaskMapper baseTaskMapper;

    public List<ProjectItemListResultBO> assembleList(List<Item> items) {
        if (items.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> itemIds = items.stream().map(Item::getId).toList();
        Map<Long, List<ItemTaskNode>> nodesByItemId = itemTaskNodeMapper.selectList(
                        new LambdaQueryWrapper<ItemTaskNode>()
                                .in(ItemTaskNode::getItemId, itemIds)
                                .orderByAsc(ItemTaskNode::getSort)
                                .orderByAsc(ItemTaskNode::getParallelSort))
                .stream()
                .collect(Collectors.groupingBy(ItemTaskNode::getItemId));
        List<ItemTaskNode> allNodes = nodesByItemId.values().stream()
                .flatMap(List::stream)
                .toList();
        List<Long> nodeIds = allNodes.stream()
                .map(ItemTaskNode::getId)
                .toList();
        Map<Long, List<TaskInstance>> instancesByNodeId;
        if (nodeIds.isEmpty()) {
            instancesByNodeId = Collections.emptyMap();
        } else {
            instancesByNodeId = taskInstanceMapper.selectList(
                            new LambdaQueryWrapper<TaskInstance>()
                                    .in(TaskInstance::getItemTaskNodeId, nodeIds)
                                    )
                    .stream()
                    .collect(Collectors.groupingBy(TaskInstance::getItemTaskNodeId));
        }

        List<Long> baseTaskIds = allNodes.stream()
                .map(ItemTaskNode::getBaseTaskId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, BaseTask> baseTaskMap = baseTaskIds.isEmpty()
                ? Collections.emptyMap()
                : baseTaskMapper.selectBatchIds(baseTaskIds).stream()
                        .collect(Collectors.toMap(BaseTask::getId, Function.identity()));

        return items.stream()
                .map(item -> assembleItem(item,
                        nodesByItemId.getOrDefault(item.getId(), Collections.emptyList()),
                        instancesByNodeId,
                        baseTaskMap))
                .toList();
    }

    ProjectItemListResultBO assembleItem(Item item, List<ItemTaskNode> nodes,
                                    Map<Long, List<TaskInstance>> instancesByNodeId,
                                    Map<Long, BaseTask> baseTaskMap) {
        int totalNodes = nodes.size();
        long completedCount = nodes.stream()
                .flatMap(n -> instancesByNodeId.getOrDefault(n.getId(), Collections.emptyList()).stream())
                .filter(i -> i.getStatus() == TaskInstanceStatus.COMPLETED)
                .count();

        Map<Integer, Long> sortCountMap = nodes.stream()
                .collect(Collectors.groupingBy(ItemTaskNode::getSort, Collectors.counting()));

        return ProjectItemListResultBO.builder()
                .id(item.getId())
                .title(item.getTitle())
                .status(item.getStatus())
                .createdAt(item.getCreatedAt())
                .updatedAt(item.getUpdatedAt())
                .progressPercent(totalNodes > 0 ? (int) (completedCount * 100 / totalNodes) : 0)
                .currentNodeName(resolveCurrentNodeName(nodes, instancesByNodeId))
                .nodes(nodes.stream()
                        .map(node -> toNodeVO(node, instancesByNodeId, sortCountMap, baseTaskMap))
                        .toList())
                .build();
    }

    String resolveCurrentNodeName(List<ItemTaskNode> nodes,
                                   Map<Long, List<TaskInstance>> instancesByNodeId) {
        for (ItemTaskNode node : nodes) {
            List<TaskInstance> instances = instancesByNodeId.getOrDefault(node.getId(), Collections.emptyList());
            if (instances.stream().anyMatch(i ->
                    i.getStatus() == TaskInstanceStatus.PENDING || i.getStatus() == TaskInstanceStatus.CLAIMED)) {
                return node.getName();
            }
        }
        return nodes.isEmpty() ? null : nodes.get(nodes.size() - 1).getName();
    }

    ProjectItemNodeResultBO toNodeVO(ItemTaskNode node,
                                Map<Long, List<TaskInstance>> instancesByNodeId,
                                Map<Integer, Long> sortCountMap,
                                Map<Long, BaseTask> baseTaskMap) {
        List<TaskInstance> instances = instancesByNodeId.getOrDefault(node.getId(), Collections.emptyList());
        TaskInstance primaryInstance = instances.isEmpty() ? null : instances.get(0);
        BaseTask baseTask = node.getBaseTaskId() == null ? null : baseTaskMap.get(node.getBaseTaskId());

        return ProjectItemNodeResultBO.builder()
                .taskInstanceId(primaryInstance != null ? primaryInstance.getId() : null)
                .baseTaskId(node.getBaseTaskId())
                .name(node.getName())
                .baseTaskIcon(baseTask != null ? baseTask.getIcon() : null)
                .baseTaskColor(baseTask != null ? baseTask.getColor() : null)
                .sort(node.getSort())
                .parallelSort(node.getParallelSort())
                .state(computeNodeState(instances))
                .taskStatus(computeTaskStatus(instances))
                .revision(primaryInstance != null
                        ? (primaryInstance.getRevision() == null ? 0L : primaryInstance.getRevision())
                        : null)
                .parallelCount(sortCountMap.getOrDefault(node.getSort(), 1L).intValue())
                .build();
    }

    ItemNodeState computeNodeState(List<TaskInstance> instances) {
        if (instances.isEmpty()) {
            return ItemNodeState.LOCKED;
        }
        boolean allCompleted = instances.stream().allMatch(i -> i.getStatus() == TaskInstanceStatus.COMPLETED);
        if (allCompleted) {
            return ItemNodeState.COMPLETED;
        }
        return ItemNodeState.IN_PROGRESS;
    }

    TaskInstanceStatus computeTaskStatus(List<TaskInstance> instances) {
        if (instances.isEmpty()) {
            return null;
        }
        if (instances.stream().allMatch(i -> i.getStatus() == TaskInstanceStatus.COMPLETED)) {
            return TaskInstanceStatus.COMPLETED;
        }
        if (instances.stream().anyMatch(i -> i.getStatus() == TaskInstanceStatus.CLAIMED)) {
            return TaskInstanceStatus.CLAIMED;
        }
        return TaskInstanceStatus.PENDING;
    }
}
