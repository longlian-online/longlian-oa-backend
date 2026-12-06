package online.longlian.app.usecase.notification.spec;

import online.longlian.app.usecase.notification.CollaborationNotificationRegistry;
import online.longlian.app.usecase.notification.CollaborationNotificationSpec;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.bo.notification.NotificationTaskSlotBO;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 面向任务实例的协作通知公共基类（用于 TASK_READY、TASK_ASSIGNED 与 TASK_COMPLETED）。
 */
@RequiredArgsConstructor
abstract class AbstractTaskInstanceNotificationSpec implements CollaborationNotificationSpec {

    private final TaskNotificationQuerySupport querySupport;

    protected abstract String formatMessage(Project project, Item item, NotificationTaskSlotBO slot);

    @Override
    public Map<Long, NotificationResolvedSourceBO> resolve(Long orgId, List<Long> sourceIds) {
        Map<Long, TaskInstance> tasks = querySupport.loadTasks(sourceIds);
        Set<Long> itemIds = tasks.values().stream().map(TaskInstance::getItemId).collect(Collectors.toSet());
        Map<Long, Item> items = querySupport.loadItems(itemIds);
        Set<Long> projectIds = items.values().stream().map(Item::getProjectId).collect(Collectors.toSet());
        Map<Long, Project> projects = querySupport.loadEnabledProjects(orgId, projectIds);
        Map<Long, List<ItemStageNodeStatusBO>> nodes = querySupport.loadNodes(tasks.values(), items, projects);

        Map<Long, NotificationResolvedSourceBO> results = new HashMap<>();
        for (Long id : sourceIds) {
            TaskInstance task = tasks.get(id);
            NotificationTaskSlotBO slot = task == null ? null : querySupport.taskSlot(task, nodes);
            if (task == null || slot == null || !querySupport.visibleTask(task, items, projects)) {
                results.put(id, CollaborationNotificationRegistry.unavailable(label()));
                continue;
            }
            Item item = items.get(task.getItemId());
            Project project = projects.get(item.getProjectId());
            NotificationSourceResultBO source = new NotificationSourceResultBO(
                    project.getId(), project.getTitle(), item.getId(), item.getTitle(), slot);
            results.put(id, new NotificationResolvedSourceBO(
                    source,
                    querySupport.projectImages(project),
                    label(),
                    formatMessage(project, item, slot),
                    TaskNotificationQuerySupport.taskPath(project.getId(), item.getId(), task.getId()),
                    null));
        }
        return results;
    }
}
