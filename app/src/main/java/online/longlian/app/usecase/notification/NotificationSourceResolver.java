package online.longlian.app.usecase.notification;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.DeletionRequestMapper;
import online.longlian.app.mapper.GroupApplicationMapper;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceRefBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResolveParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.bo.notification.NotificationTaskSlotBO;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.pojo.entity.DeletionRequest;
import online.longlian.app.pojo.entity.GroupApplication;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.service.workflow.task.stage.SlotLabels;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 通知联合读视图直接批量读取跨领域 Mapper，避免逐条详情 N+1，
 * 也避免通过任务写服务形成 TaskInstanceService → InboxNotificationService → TaskInstanceService 循环。
 */
@Component
@RequiredArgsConstructor
public class NotificationSourceResolver {
    private final TaskInstanceMapper taskInstanceMapper;
    private final TaskSubmissionMapper taskSubmissionMapper;
    private final ItemMapper itemMapper;
    private final ProjectMapper projectMapper;
    private final GroupApplicationMapper groupApplicationMapper;
    private final DeletionRequestMapper deletionRequestMapper;
    private final UserMapper userMapper;

    public Map<Long, NotificationResolvedSourceBO> resolve(NotificationSourceResolveParamsBO params) {
        if (params.getSources().isEmpty()) {
            return Map.of();
        }
        Map<InboxNotificationKind, List<NotificationSourceRefBO>> groups = params.getSources().stream()
                .collect(Collectors.groupingBy(NotificationSourceRefBO::getKind,
                        () -> new EnumMap<>(InboxNotificationKind.class), Collectors.toList()));
        List<Long> rejectedSubmissionIds = sourceIds(groups.getOrDefault(InboxNotificationKind.TASK_REJECTED, List.of()));
        Map<Long, TaskSubmission> rejectedSubmissions = rejectedSubmissionIds.isEmpty() ? Map.of()
                : taskSubmissionMapper.selectBatchIds(rejectedSubmissionIds).stream()
                        .collect(Collectors.toMap(TaskSubmission::getId, Function.identity()));
        List<Long> rejectedTaskIds = rejectedSubmissions.values().stream()
                .filter(submission -> submission.getStatus() == TaskSubmissionStatus.REJECTED)
                .map(TaskSubmission::getTaskInstanceId).filter(Objects::nonNull).distinct().toList();
        List<Long> taskIds = java.util.stream.Stream.concat(
                        java.util.stream.Stream.concat(
                                sourceIds(groups.getOrDefault(InboxNotificationKind.TASK_READY, List.of())).stream(),
                                sourceIds(groups.getOrDefault(InboxNotificationKind.TASK_ASSIGNED, List.of())).stream()),
                        rejectedTaskIds.stream())
                .distinct().toList();
        Map<Long, TaskInstance> tasks = taskIds.isEmpty() ? Map.of() : taskInstanceMapper.selectBatchIds(taskIds)
                .stream().collect(Collectors.toMap(TaskInstance::getId, Function.identity()));
        Set<Long> itemIds = new HashSet<>(sourceIds(groups.getOrDefault(InboxNotificationKind.ITEM_COMPLETED, List.of())));
        tasks.values().forEach(task -> itemIds.add(task.getItemId()));
        Map<Long, Item> items = itemIds.isEmpty() ? Map.of() : itemMapper.selectBatchIds(itemIds).stream()
                .collect(Collectors.toMap(Item::getId, Function.identity()));
        List<Long> projectIds = items.values().stream().map(Item::getProjectId).distinct().toList();
        Map<Long, Project> projects = projectIds.isEmpty() ? Map.of() : projectMapper.selectList(
                new LambdaQueryWrapper<Project>().in(Project::getId, projectIds)
                        .eq(Project::getOrgId, params.getOrgId()).eq(Project::getResourceStatus, Status.ENABLED))
                .stream().collect(Collectors.toMap(Project::getId, Function.identity()));
        List<Long> taskItemIds = tasks.values().stream()
                .filter(task -> visibleTask(task, items, projects))
                .map(TaskInstance::getItemId).distinct().toList();
        Map<Long, List<ItemStageNodeStatusBO>> nodes = taskItemIds.isEmpty() ? Map.of()
                : taskInstanceMapper.selectItemStageNodeStatuses(taskItemIds).stream()
                        .collect(Collectors.groupingBy(ItemStageNodeStatusBO::getItemId));
        Map<Long, NotificationResolvedSourceBO> results = new HashMap<>();
        for (var group : groups.entrySet()) {
            Map<Long, NotificationResolvedSourceBO> sources = switch (group.getKey()) {
                case TASK_READY, TASK_ASSIGNED -> resolveTaskSources(sourceIds(group.getValue()), tasks, items, projects, nodes);
                case TASK_REJECTED -> resolveRejectedSources(sourceIds(group.getValue()), rejectedSubmissions,
                        tasks, items, projects, nodes);
                case ITEM_COMPLETED -> resolveItemSources(sourceIds(group.getValue()), items, projects);
                case JOIN_APPLICATION -> resolveJoinSources(params.getOrgId(), sourceIds(group.getValue()));
                case DELETION_REQUEST -> resolveDeletionSources(params.getOrgId(), sourceIds(group.getValue()));
                case PROJECT_LEADER_TRANSFERRED -> resolveProjectSources(params.getOrgId(), sourceIds(group.getValue()));
            };
            for (NotificationSourceRefBO ref : group.getValue()) {
                results.put(ref.getNotificationId(), sources.get(ref.getSourceId()));
            }
        }
        return results;
    }

    private List<Long> sourceIds(List<NotificationSourceRefBO> refs) {
        return refs.stream().map(NotificationSourceRefBO::getSourceId).distinct().toList();
    }

    private boolean visibleTask(TaskInstance task, Map<Long, Item> items, Map<Long, Project> projects) {
        Item item = items.get(task.getItemId());
        return item != null && Objects.equals(task.getProjectId(), item.getProjectId())
                && projects.containsKey(item.getProjectId());
    }

    private Map<Long, NotificationResolvedSourceBO> resolveTaskSources(List<Long> ids, Map<Long, TaskInstance> tasks,
            Map<Long, Item> items, Map<Long, Project> projects, Map<Long, List<ItemStageNodeStatusBO>> nodes) {
        Map<Long, NotificationResolvedSourceBO> sources = new HashMap<>();
        for (Long id : ids) {
            TaskInstance task = tasks.get(id);
            NotificationTaskSlotBO slot = task == null ? null : taskSlot(task, nodes);
            if (task == null || slot == null || !visibleTask(task, items, projects)) {
                sources.put(id, unavailable());
                continue;
            }
            Item item = items.get(task.getItemId());
            Project project = projects.get(item.getProjectId());
            sources.put(id, resolved(project, item, slot));
        }
        return sources;
    }

    /**
     * 打回通知的来源ID是提交记录：只接受已打回提交，再合并其任务实例读视图。
     * 打回意见取那一版提交的 review_comment，不读任务实例上的最新提交。
     */
    private Map<Long, NotificationResolvedSourceBO> resolveRejectedSources(List<Long> ids,
            Map<Long, TaskSubmission> submissions, Map<Long, TaskInstance> tasks, Map<Long, Item> items,
            Map<Long, Project> projects, Map<Long, List<ItemStageNodeStatusBO>> nodes) {
        Map<Long, NotificationResolvedSourceBO> sources = new HashMap<>();
        for (Long id : ids) {
            TaskSubmission submission = submissions.get(id);
            TaskInstance task = submission == null || submission.getTaskInstanceId() == null
                    ? null : tasks.get(submission.getTaskInstanceId());
            NotificationTaskSlotBO slot = task == null ? null : taskSlot(task, nodes);
            if (submission == null || submission.getStatus() != TaskSubmissionStatus.REJECTED
                    || task == null || slot == null || !visibleTask(task, items, projects)) {
                sources.put(id, unavailable());
                continue;
            }
            Item item = items.get(task.getItemId());
            Project project = projects.get(item.getProjectId());
            NotificationSourceResultBO source = NotificationSourceResultBO.builder()
                    .projectId(project.getId()).projectTitle(project.getTitle())
                    .itemId(item.getId()).itemTitle(item.getTitle())
                    .taskSlot(slot)
                    .taskInstanceId(task.getId())
                    .reviewComment(reviewComment(submission.getReviewComment()))
                    .build();
            sources.put(id, new NotificationResolvedSourceBO(source, projectImages(project)));
        }
        return sources;
    }

    private NotificationTaskSlotBO taskSlot(TaskInstance task, Map<Long, List<ItemStageNodeStatusBO>> nodes) {
        List<ItemStageNodeStatusBO> itemNodes = nodes.getOrDefault(task.getItemId(), List.of());
        ItemStageNodeStatusBO node = itemNodes.stream()
                .filter(candidate -> task.getItemTaskNodeId().equals(candidate.getNodeId())).findFirst().orElse(null);
        if (node == null) {
            return null;
        }
        SlotLabels.Position position = SlotLabels.of(node.getNodeId(), itemNodes);
        return new NotificationTaskSlotBO(node.getNodeName(), position.slotIndex(), position.slotTotal(),
                position.serialStep());
    }

    private String reviewComment(String comment) {
        if (!StringUtils.hasText(comment)) {
            return null;
        }
        return comment.trim();
    }

    private Map<Long, NotificationResolvedSourceBO> resolveItemSources(List<Long> ids, Map<Long, Item> items,
                                                                       Map<Long, Project> projects) {
        Map<Long, NotificationResolvedSourceBO> sources = new HashMap<>();
        for (Long id : ids) {
            Item item = items.get(id);
            Project project = item == null ? null : projects.get(item.getProjectId());
            if (project == null) {
                sources.put(id, unavailable());
                continue;
            }
            sources.put(id, resolved(project, item, null));
        }
        return sources;
    }


    private Map<Long, NotificationResolvedSourceBO> resolveJoinSources(Long orgId, List<Long> ids) {
        Map<Long, GroupApplication> applications = ids.isEmpty() ? Map.of()
                : groupApplicationMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(GroupApplication::getId, Function.identity()));
        List<Long> applicantIds = applications.values().stream()
                .filter(application -> orgId.equals(application.getOrgId()))
                .map(GroupApplication::getUserId).filter(Objects::nonNull).distinct().toList();
        Map<Long, User> applicants = applicantIds.isEmpty() ? Map.of() : userMapper.selectBatchIds(applicantIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Map<Long, NotificationResolvedSourceBO> sources = new HashMap<>();
        for (Long id : ids) {
            GroupApplication application = applications.get(id);
            String applicantName = application == null ? "" : applicantName(application);
            if (application == null || !orgId.equals(application.getOrgId()) || !StringUtils.hasText(applicantName)) {
                sources.put(id, unavailable());
                continue;
            }
            User applicant = application.getUserId() == null ? null : applicants.get(application.getUserId());
            List<Long> images = applicant != null && applicant.getAvatarFileId() != null && applicant.getAvatarFileId() > 0
                    ? List.of(applicant.getAvatarFileId()) : List.of();
            sources.put(id, new NotificationResolvedSourceBO(NotificationSourceResultBO.builder()
                    .applicantName(applicantName).build(), images));
        }
        return sources;
    }

    private Map<Long, NotificationResolvedSourceBO> resolveDeletionSources(Long orgId, List<Long> ids) {
        List<DeletionRequest> requests = ids.isEmpty() ? List.of() : deletionRequestMapper.selectBatchIds(ids);
        Map<Long, DeletionRequest> byId = requests.stream()
                .collect(Collectors.toMap(DeletionRequest::getId, Function.identity()));
        List<Long> requesterIds = requests.stream()
                .filter(request -> orgId.equals(request.getOrgId()))
                .map(DeletionRequest::getRequesterId).filter(Objects::nonNull).distinct().toList();
        Map<Long, User> users = requesterIds.isEmpty() ? Map.of() : userMapper.selectBatchIds(requesterIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        List<Long> projectIds = requests.stream().filter(request -> orgId.equals(request.getOrgId()))
                .map(DeletionRequest::getProjectId).filter(Objects::nonNull).distinct().toList();
        Map<Long, Project> projects = projectIds.isEmpty() ? Map.of() : projectMapper.selectList(
                new LambdaQueryWrapper<Project>().in(Project::getId, projectIds)
                        .eq(Project::getOrgId, orgId).eq(Project::getResourceStatus, Status.ENABLED))
                .stream().collect(Collectors.toMap(Project::getId, Function.identity()));
        Map<Long, NotificationResolvedSourceBO> sources = new HashMap<>();
        for (Long id : ids) {
            DeletionRequest request = byId.get(id);
            String requesterName = request == null ? null : displayName(users.get(request.getRequesterId()));
            if (request == null || !orgId.equals(request.getOrgId()) || requesterName == null
                    || request.getTargetType() == null || !StringUtils.hasText(request.getTargetTitle())) {
                sources.put(id, unavailable());
                continue;
            }
            sources.put(id, new NotificationResolvedSourceBO(NotificationSourceResultBO.builder()
                    .requesterName(requesterName)
                    .targetType(request.getTargetType().name())
                    .targetTitle(request.getTargetTitle().trim())
                    .build(), projectImages(projects.get(request.getProjectId()))));
        }
        return sources;
    }

    private String applicantName(GroupApplication application) {
        if (StringUtils.hasText(application.getNickname())) {
            return application.getNickname().trim();
        }
        if (StringUtils.hasText(application.getUsername())) {
            return application.getUsername().trim();
        }
        return "";
    }

    private String displayName(User user) {
        if (user != null && StringUtils.hasText(user.getNickname())) {
            return user.getNickname().trim();
        }
        if (user != null && StringUtils.hasText(user.getUsername())) {
            return user.getUsername().trim();
        }
        return null;
    }

    private NotificationResolvedSourceBO unavailable() {
        return new NotificationResolvedSourceBO(null, List.of());
    }

    private Map<Long, NotificationResolvedSourceBO> resolveProjectSources(Long orgId, List<Long> ids) {
        Map<Long, Project> projects = ids.isEmpty() ? Map.of() : projectMapper.selectList(
                new LambdaQueryWrapper<Project>().in(Project::getId, ids)
                        .eq(Project::getOrgId, orgId).eq(Project::getResourceStatus, Status.ENABLED))
                .stream().collect(Collectors.toMap(Project::getId, Function.identity()));
        Map<Long, NotificationResolvedSourceBO> sources = new HashMap<>();
        for (Long id : ids) {
            Project project = projects.get(id);
            if (project == null) {
                sources.put(id, unavailable());
                continue;
            }
            sources.put(id, new NotificationResolvedSourceBO(NotificationSourceResultBO.builder()
                    .projectId(project.getId())
                    .projectTitle(project.getTitle())
                    .build(), projectImages(project)));
        }
        return sources;
    }

    private List<Long> projectImages(Project project) {
        if (project == null) {
            return List.of();
        }
        List<Long> images = new ArrayList<>(2);
        if (project.getThumbnailFileId() != null && project.getThumbnailFileId() > 0) {
            images.add(project.getThumbnailFileId());
        }
        if (project.getCoverFileId() != null && project.getCoverFileId() > 0 && !images.contains(project.getCoverFileId())) {
            images.add(project.getCoverFileId());
        }
        return images;
    }

    private NotificationResolvedSourceBO resolved(Project project, Item item, NotificationTaskSlotBO taskSlot) {
        return new NotificationResolvedSourceBO(new NotificationSourceResultBO(project.getId(), project.getTitle(),
                item.getId(), item.getTitle(), taskSlot), projectImages(project));
    }
}
