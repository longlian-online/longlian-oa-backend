package online.longlian.app.usecase.notification.spec;

import online.longlian.app.usecase.notification.CollaborationNotificationRegistry;
import online.longlian.app.usecase.notification.CollaborationNotificationSpec;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class ItemCompletedNotificationSpec implements CollaborationNotificationSpec {

    private final TaskNotificationQuerySupport querySupport;

    @Override
    public InboxNotificationKind kind() {
        return InboxNotificationKind.ITEM_COMPLETED;
    }

    @Override
    public String label() {
        return "项目完成";
    }

    @Override
    public String preferenceHint() {
        return "你创建的项目全部完成时发送邮件。";
    }

    @Override
    public Map<Long, NotificationResolvedSourceBO> resolve(Long orgId, List<Long> sourceIds) {
        Map<Long, Item> items = querySupport.loadItems(sourceIds);
        Set<Long> projectIds = items.values().stream().map(Item::getProjectId).collect(Collectors.toSet());
        Map<Long, Project> projects = querySupport.loadEnabledProjects(orgId, projectIds);

        Map<Long, NotificationResolvedSourceBO> results = new HashMap<>();
        for (Long id : sourceIds) {
            Item item = items.get(id);
            Project project = item == null ? null : projects.get(item.getProjectId());
            if (project == null) {
                results.put(id, CollaborationNotificationRegistry.unavailable(label()));
                continue;
            }
            NotificationSourceResultBO source = new NotificationSourceResultBO(
                    project.getId(), project.getTitle(), item.getId(), item.getTitle(), null);
            String message = TaskNotificationQuerySupport.taskTitle(project, item) + "的全部任务已完成。";
            results.put(id, new NotificationResolvedSourceBO(
                    source,
                    querySupport.projectImages(project),
                    label(),
                    message,
                    TaskNotificationQuerySupport.itemPath(project.getId(), item.getId()),
                    null));
        }
        return results;
    }
}
