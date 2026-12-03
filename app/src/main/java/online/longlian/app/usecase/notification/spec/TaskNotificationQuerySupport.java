package online.longlian.app.usecase.notification.spec;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.pojo.bo.notification.NotificationTaskSlotBO;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.service.workflow.task.stage.SlotLabels;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 协作通知公共查询与格式化辅助（供各 Spec 复用）。
 */
@Component
@RequiredArgsConstructor
public class TaskNotificationQuerySupport {

    private final TaskInstanceMapper taskInstanceMapper;
    private final ItemMapper itemMapper;
    private final ProjectMapper projectMapper;

    Map<Long, TaskInstance> loadTasks(Collection<Long> taskIds) {
        if (taskIds == null || taskIds.isEmpty()) {
            return Map.of();
        }
        return taskInstanceMapper.selectBatchIds(taskIds).stream()
                .collect(Collectors.toMap(TaskInstance::getId, Function.identity()));
    }

    Map<Long, Item> loadItems(Collection<Long> itemIds) {
        if (itemIds == null || itemIds.isEmpty()) {
            return Map.of();
        }
        return itemMapper.selectBatchIds(itemIds).stream()
                .collect(Collectors.toMap(Item::getId, Function.identity()));
    }

    Map<Long, Project> loadEnabledProjects(Long orgId, Collection<Long> projectIds) {
        if (projectIds == null || projectIds.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = projectIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return projectMapper.selectList(new LambdaQueryWrapper<Project>()
                        .in(Project::getId, ids)
                        .eq(Project::getOrgId, orgId)
                        .eq(Project::getResourceStatus, Status.ENABLED))
                .stream()
                .collect(Collectors.toMap(Project::getId, Function.identity()));
    }

    Map<Long, List<ItemStageNodeStatusBO>> loadNodes(Collection<TaskInstance> tasks, Map<Long, Item> items,
                                                     Map<Long, Project> projects) {
        List<Long> taskItemIds = tasks.stream()
                .filter(task -> visibleTask(task, items, projects))
                .map(TaskInstance::getItemId)
                .distinct()
                .toList();
        if (taskItemIds.isEmpty()) {
            return Map.of();
        }
        return taskInstanceMapper.selectItemStageNodeStatuses(taskItemIds).stream()
                .collect(Collectors.groupingBy(ItemStageNodeStatusBO::getItemId));
    }

    boolean visibleTask(TaskInstance task, Map<Long, Item> items, Map<Long, Project> projects) {
        Item item = items.get(task.getItemId());
        return item != null && Objects.equals(task.getProjectId(), item.getProjectId())
                && projects.containsKey(item.getProjectId());
    }

    NotificationTaskSlotBO taskSlot(TaskInstance task, Map<Long, List<ItemStageNodeStatusBO>> nodes) {
        List<ItemStageNodeStatusBO> itemNodes = nodes.getOrDefault(task.getItemId(), List.of());
        ItemStageNodeStatusBO node = itemNodes.stream()
                .filter(candidate -> task.getItemTaskNodeId().equals(candidate.getNodeId()))
                .findFirst()
                .orElse(null);
        if (node == null) {
            return null;
        }
        SlotLabels.Position position = SlotLabels.of(node.getNodeId(), itemNodes);
        return new NotificationTaskSlotBO(node.getNodeName(), position.slotIndex(), position.slotTotal(),
                position.serialStep());
    }

    List<Long> projectImages(Project project) {
        if (project == null) {
            return List.of();
        }
        List<Long> images = new ArrayList<>(2);
        if (project.getThumbnailFileId() != null && project.getThumbnailFileId() > 0) {
            images.add(project.getThumbnailFileId());
        }
        if (project.getCoverFileId() != null && project.getCoverFileId() > 0
                && !images.contains(project.getCoverFileId())) {
            images.add(project.getCoverFileId());
        }
        return images;
    }

    static String taskTitle(Project project, Item item) {
        return "「" + project.getTitle() + " · " + item.getTitle() + "」";
    }

    static String itemPath(Long projectId, Long itemId) {
        return "/dashboard/planning/" + projectId + "/items/" + itemId;
    }

    static String taskPath(Long projectId, Long itemId, Long taskInstanceId) {
        return itemPath(projectId, itemId) + "?taskInstanceId=" + taskInstanceId;
    }
}
