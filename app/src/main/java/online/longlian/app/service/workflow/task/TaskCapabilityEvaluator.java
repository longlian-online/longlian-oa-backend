package online.longlian.app.service.workflow.task;

import online.longlian.app.pojo.bo.workflow.task.TaskInstanceCapabilitiesBO;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.common.enumeration.TaskInstanceStatus;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 计算当前用户对项目下全部任务实例的操作能力，与服务端命令校验口径保持一致。
 */
public final class TaskCapabilityEvaluator {

    private TaskCapabilityEvaluator() {
    }

    public static Map<Long, TaskInstanceCapabilitiesBO> evaluateAll(
            List<ItemTaskNode> allNodes,
            List<TaskInstance> allInstances,
            Long currentUserId,
            boolean canManage) {
        if (allInstances == null || allInstances.isEmpty()) {
            return Map.of();
        }
        Map<Long, ItemTaskNode> nodeById = allNodes == null
                ? Map.of()
                : allNodes.stream().collect(Collectors.toMap(ItemTaskNode::getId, Function.identity(), (a, b) -> a));
        Map<Long, TaskInstance> instanceByNodeId = allInstances.stream()
                .filter(instance -> instance.getItemTaskNodeId() != null)
                .collect(Collectors.toMap(TaskInstance::getItemTaskNodeId, Function.identity(), (a, b) -> a));

        Map<Long, TaskInstanceCapabilitiesBO> result = new HashMap<>(allInstances.size());
        for (TaskInstance instance : allInstances) {
            result.put(
                    instance.getId(),
                    evaluateOne(instance, allNodes, allInstances, nodeById, instanceByNodeId, currentUserId, canManage));
        }
        return result;
    }

    private static TaskInstanceCapabilitiesBO evaluateOne(
            TaskInstance instance,
            List<ItemTaskNode> allNodes,
            List<TaskInstance> allInstances,
            Map<Long, ItemTaskNode> nodeById,
            Map<Long, TaskInstance> instanceByNodeId,
            Long currentUserId,
            boolean canManage) {
        ItemTaskNode node = nodeById.get(instance.getItemTaskNodeId());
        Integer currentSort = node != null ? node.getSort() : null;
        boolean hasRevision = instance.getRevision() != null;
        boolean isAssignee = currentUserId != null && Objects.equals(instance.getAssigneeId(), currentUserId);
        boolean previousStagesCompleted = arePreviousStagesCompleted(allNodes, instanceByNodeId, currentSort);
        boolean hasLaterCompleted = hasLaterStageCompletion(allInstances, nodeById, currentSort);
        boolean nextStageAssignee = isNextStageClaimedByUser(allNodes, allInstances, nodeById, currentSort, currentUserId);

        TaskInstanceStatus status = instance.getStatus();
        boolean canClaim = status == TaskInstanceStatus.PENDING;
        boolean canSubmit = status == TaskInstanceStatus.CLAIMED && isAssignee && previousStagesCompleted;
        boolean canSaveDraft = status == TaskInstanceStatus.CLAIMED && isAssignee;
        boolean canAbandon = status == TaskInstanceStatus.CLAIMED && isAssignee && hasRevision;
        boolean canReset = status == TaskInstanceStatus.COMPLETED && isAssignee;
        boolean canReject = status == TaskInstanceStatus.COMPLETED
                && hasRevision
                && !hasLaterCompleted
                && (canManage || nextStageAssignee);
        boolean canCancelClaim = status == TaskInstanceStatus.CLAIMED
                && hasRevision
                && canManage
                && !hasLaterCompleted;
        boolean canAssign = status == TaskInstanceStatus.PENDING && hasRevision && canManage;
        boolean canProxySubmit = status == TaskInstanceStatus.PENDING
                && hasRevision
                && canManage
                && previousStagesCompleted;

        return new TaskInstanceCapabilitiesBO(
                canClaim,
                canSubmit,
                canSaveDraft,
                canAbandon,
                canReset,
                canReject,
                canCancelClaim,
                canAssign,
                canProxySubmit);
    }

    private static boolean arePreviousStagesCompleted(
            List<ItemTaskNode> allNodes,
            Map<Long, TaskInstance> instanceByNodeId,
            Integer currentSort) {
        if (currentSort == null || allNodes == null) {
            return false;
        }
        for (ItemTaskNode candidate : allNodes) {
            if (candidate.getSort() != null && candidate.getSort() < currentSort) {
                TaskInstance prevInstance = instanceByNodeId.get(candidate.getId());
                if (prevInstance == null || prevInstance.getStatus() != TaskInstanceStatus.COMPLETED) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean hasLaterStageCompletion(
            List<TaskInstance> allInstances,
            Map<Long, ItemTaskNode> nodeById,
            Integer currentSort) {
        if (currentSort == null) {
            return false;
        }
        for (TaskInstance candidate : allInstances) {
            if (candidate.getStatus() != TaskInstanceStatus.COMPLETED) {
                continue;
            }
            ItemTaskNode node = nodeById.get(candidate.getItemTaskNodeId());
            if (node != null && node.getSort() != null && node.getSort() > currentSort) {
                return true;
            }
        }
        return false;
    }

    private static boolean isNextStageClaimedByUser(
            List<ItemTaskNode> allNodes,
            List<TaskInstance> allInstances,
            Map<Long, ItemTaskNode> nodeById,
            Integer currentSort,
            Long currentUserId) {
        if (currentSort == null || currentUserId == null || allNodes == null) {
            return false;
        }
        Integer nextSort = null;
        for (ItemTaskNode node : allNodes) {
            Integer sort = node.getSort();
            if (sort != null && sort > currentSort && (nextSort == null || sort < nextSort)) {
                nextSort = sort;
            }
        }
        if (nextSort == null) {
            return false;
        }
        for (TaskInstance candidate : allInstances) {
            if (candidate.getStatus() != TaskInstanceStatus.CLAIMED
                    || !Objects.equals(candidate.getAssigneeId(), currentUserId)) {
                continue;
            }
            ItemTaskNode node = nodeById.get(candidate.getItemTaskNodeId());
            if (node != null && Objects.equals(node.getSort(), nextSort)) {
                return true;
            }
        }
        return false;
    }
}
