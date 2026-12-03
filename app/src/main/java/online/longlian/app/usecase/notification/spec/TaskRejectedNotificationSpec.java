package online.longlian.app.usecase.notification.spec;

import online.longlian.app.usecase.notification.CollaborationNotificationRegistry;
import online.longlian.app.usecase.notification.CollaborationNotificationSpec;
import online.longlian.app.usecase.notification.InboxEmailCopy;

import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.bo.notification.NotificationTaskSlotBO;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class TaskRejectedNotificationSpec implements CollaborationNotificationSpec {

    private final TaskSubmissionMapper taskSubmissionMapper;
    private final TaskNotificationQuerySupport querySupport;

    @Override
    public InboxNotificationKind kind() {
        return InboxNotificationKind.TASK_REJECTED;
    }

    @Override
    public String label() {
        return "任务打回";
    }

    @Override
    public String preferenceHint() {
        return "你提交的任务被打回时发送邮件。";
    }

    @Override
    public Map<Long, NotificationResolvedSourceBO> resolve(Long orgId, List<Long> sourceIds) {
        Map<Long, TaskSubmission> submissions = sourceIds.isEmpty() ? Map.of()
                : taskSubmissionMapper.selectBatchIds(sourceIds).stream()
                        .collect(Collectors.toMap(TaskSubmission::getId, Function.identity()));
        List<Long> taskIds = submissions.values().stream()
                .filter(submission -> submission.getStatus() == TaskSubmissionStatus.REJECTED)
                .map(TaskSubmission::getTaskInstanceId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, TaskInstance> tasks = querySupport.loadTasks(taskIds);
        Set<Long> itemIds = tasks.values().stream().map(TaskInstance::getItemId).collect(Collectors.toSet());
        Map<Long, Item> items = querySupport.loadItems(itemIds);
        Set<Long> projectIds = items.values().stream().map(Item::getProjectId).collect(Collectors.toSet());
        Map<Long, Project> projects = querySupport.loadEnabledProjects(orgId, projectIds);
        Map<Long, List<ItemStageNodeStatusBO>> nodes = querySupport.loadNodes(tasks.values(), items, projects);

        Map<Long, NotificationResolvedSourceBO> results = new HashMap<>();
        for (Long id : sourceIds) {
            TaskSubmission submission = submissions.get(id);
            TaskInstance task = submission == null || submission.getTaskInstanceId() == null
                    ? null : tasks.get(submission.getTaskInstanceId());
            NotificationTaskSlotBO slot = task == null ? null : querySupport.taskSlot(task, nodes);
            if (submission == null || submission.getStatus() != TaskSubmissionStatus.REJECTED
                    || task == null || slot == null || !querySupport.visibleTask(task, items, projects)) {
                results.put(id, CollaborationNotificationRegistry.unavailable(label()));
                continue;
            }
            Item item = items.get(task.getItemId());
            Project project = projects.get(item.getProjectId());
            String reviewComment = StringUtils.hasText(submission.getReviewComment())
                    ? submission.getReviewComment().trim() : null;
            NotificationSourceResultBO source = NotificationSourceResultBO.builder()
                    .projectId(project.getId())
                    .projectTitle(project.getTitle())
                    .itemId(item.getId())
                    .itemTitle(item.getTitle())
                    .taskSlot(slot)
                    .taskInstanceId(task.getId())
                    .reviewComment(reviewComment)
                    .build();
            String message = TaskNotificationQuerySupport.taskTitle(project, item)
                    + "的「" + InboxEmailCopy.slotLabel(slot) + "」被打回，请修改后重新提交。"
                    + (reviewComment != null ? "打回意见：" + reviewComment : "");
            results.put(id, new NotificationResolvedSourceBO(
                    source,
                    querySupport.projectImages(project),
                    label(),
                    message,
                    TaskNotificationQuerySupport.taskPath(project.getId(), item.getId(), task.getId()),
                    null));
        }
        return results;
    }
}
