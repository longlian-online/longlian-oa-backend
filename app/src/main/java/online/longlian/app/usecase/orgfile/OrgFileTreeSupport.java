package online.longlian.app.usecase.orgfile;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.ProjectTypeMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.common.ActivatedResourceResultBO;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.app.pojo.bo.common.TaskFormValuesResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileEntryResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileTypeItemBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectType;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.infra.storage.ResourceDeprecationService;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.common.enumeration.OrgFileEntryKind;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 组织文件目录树共享支撑：统一加载类型/企划/项目/节点/提交与表单文件提取。
 */
@Component
@RequiredArgsConstructor
class OrgFileTreeSupport {

    static final String TASK_SUBMIT = "task_submit";
    static final String AVAILABLE = "available";
    static final String UNAVAILABLE = "unavailable";
    static final List<TaskSubmissionStatus> LISTED_STATUSES = List.of(
            TaskSubmissionStatus.SUBMITTED, TaskSubmissionStatus.REJECTED, TaskSubmissionStatus.RESET);
    private static final Comparator<ItemTaskNode> NODE_ORDER = Comparator
            .comparing(ItemTaskNode::getSort, Comparator.nullsLast(Integer::compareTo))
            .thenComparing(ItemTaskNode::getParallelSort, Comparator.nullsFirst(Integer::compareTo))
            .thenComparing(ItemTaskNode::getId, Comparator.nullsLast(Long::compareTo));

    private final ProjectMapper projectMapper;
    private final ProjectTypeMapper projectTypeMapper;
    private final ItemMapper itemMapper;
    private final ItemTaskNodeMapper itemTaskNodeMapper;
    private final TaskInstanceMapper taskInstanceMapper;
    private final TaskSubmissionMapper taskSubmissionMapper;
    private final UserMapper userMapper;
    private final TaskFormService taskFormService;
    private final ResourceDeprecationService resourceDeprecationService;

    record PendingFile(
            ItemTaskNode node,
            TaskInstance instance,
            TaskSubmission submission,
            TaskFormFieldBO field,
            Long fileId,
            String submitterName,
            String subtitle,
            String projectTitle,
            String itemTitle) {
    }

    record CurrentFile(TaskFormFieldBO field, String taskName, Integer versionNo) {
    }

    record TaskGroup(Long baseTaskId, String name, LocalDateTime createdAt) {
    }

    AppException missing(String message) {
        return new AppException(ResultCode.DATA_NOT_EXIT, message);
    }

    ProjectType requireType(Long typeId, Long orgId) {
        ProjectType type = projectTypeMapper.selectById(typeId);
        if (type == null || !Objects.equals(type.getOrgId(), orgId)) {
            throw missing("企划类型不存在");
        }
        return type;
    }

    Project requireProject(Long projectId, Long orgId) {
        Project project = projectMapper.selectById(projectId);
        if (project == null || !Objects.equals(project.getOrgId(), orgId)) {
            throw missing("企划不存在");
        }
        return project;
    }

    ProjectType typeOf(Project project, Long requestedTypeId) {
        if (requestedTypeId != null && !requestedTypeId.equals(project.getTypeId())) {
            throw missing("企划不存在");
        }
        if (project.getTypeId() == null) {
            return null;
        }
        ProjectType type = projectTypeMapper.selectById(project.getTypeId());
        if (type == null || !Objects.equals(type.getOrgId(), project.getOrgId())) {
            return null;
        }
        return type;
    }

    String typeName(Project project) {
        if (project.getTypeId() == null) {
            return null;
        }
        ProjectType type = projectTypeMapper.selectById(project.getTypeId());
        if (type == null || !Objects.equals(type.getOrgId(), project.getOrgId())) {
            return null;
        }
        return type.getName();
    }

    Item requireItem(Long itemId, Long projectId, Long orgId) {
        Item item = itemMapper.selectById(itemId);
        if (item == null) {
            throw missing("项目不存在");
        }
        Project project = requireProject(item.getProjectId(), orgId);
        if (projectId != null && !projectId.equals(project.getId())) {
            throw missing("项目不存在");
        }
        return item;
    }

    List<Item> itemsOf(Project project) {
        return itemMapper.selectList(new LambdaQueryWrapper<Item>()
                .eq(Item::getProjectId, project.getId())
                .orderByAsc(Item::getSort)
                .orderByAsc(Item::getId));
    }

    List<ItemTaskNode> nodesOf(List<Item> items) {
        if (items.isEmpty()) {
            return List.of();
        }
        List<Long> itemIds = items.stream().map(Item::getId).toList();
        return itemTaskNodeMapper.selectList(new LambdaQueryWrapper<ItemTaskNode>()
                .in(ItemTaskNode::getItemId, itemIds)
                .orderByAsc(ItemTaskNode::getSort)
                .orderByAsc(ItemTaskNode::getParallelSort)
                .orderByAsc(ItemTaskNode::getId));
    }

    /**
     * 任务目录来自企划里仍在的项目任务节点。原子任务后来被删除或停用时，节点仍保留当时的标识和名称。
     */
    List<TaskGroup> taskGroups(List<Item> items) {
        List<ItemTaskNode> nodes = new ArrayList<>(nodesOf(items));
        nodes.sort(NODE_ORDER);
        Map<Long, TaskGroup> groups = new LinkedHashMap<>();
        for (ItemTaskNode node : nodes) {
            if (node.getBaseTaskId() == null) {
                continue;
            }
            groups.merge(
                    node.getBaseTaskId(),
                    new TaskGroup(node.getBaseTaskId(), taskFolderName(node), node.getCreatedAt()),
                    (existing, incoming) -> new TaskGroup(
                            existing.baseTaskId(),
                            existing.name(),
                            earliest(existing.createdAt(), incoming.createdAt())));
        }
        return List.copyOf(groups.values());
    }

    private static LocalDateTime earliest(LocalDateTime a, LocalDateTime b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a.isBefore(b) ? a : b;
    }

    private static String taskFolderName(ItemTaskNode node) {
        String name = node.getName();
        if (name == null || name.isBlank()) {
            return "未命名";
        }
        return name;
    }

    Map<Long, List<TaskInstance>> instancesByNode(Long itemId) {
        List<TaskInstance> instances = taskInstanceMapper.selectList(new LambdaQueryWrapper<TaskInstance>()
                .eq(TaskInstance::getItemId, itemId)
                .orderByAsc(TaskInstance::getId));
        Map<Long, List<TaskInstance>> byNode = new HashMap<>();
        for (TaskInstance instance : instances) {
            byNode.computeIfAbsent(instance.getItemTaskNodeId(), key -> new ArrayList<>()).add(instance);
        }
        return byNode;
    }

    List<TaskSubmission> listedSubmissions(Long itemId) {
        return taskSubmissionMapper.selectList(new LambdaQueryWrapper<TaskSubmission>()
                .eq(TaskSubmission::getItemId, itemId)
                .in(TaskSubmission::getStatus, LISTED_STATUSES));
    }

    List<TaskSubmission> submissionsOf(Long instanceId) {
        List<TaskSubmission> submissions = new ArrayList<>(taskSubmissionMapper.selectList(
                new LambdaQueryWrapper<TaskSubmission>()
                        .eq(TaskSubmission::getTaskInstanceId, instanceId)
                        .in(TaskSubmission::getStatus, LISTED_STATUSES)));
        submissions.sort(submissionOrder().reversed());
        return submissions;
    }

    Map<Long, List<TaskSubmission>> versionsByInstance(List<TaskSubmission> submissions) {
        Map<Long, List<TaskSubmission>> grouped = new HashMap<>();
        for (TaskSubmission submission : submissions) {
            grouped.computeIfAbsent(submission.getTaskInstanceId(), key -> new ArrayList<>()).add(submission);
        }
        for (List<TaskSubmission> versions : grouped.values()) {
            versions.sort(submissionOrder().reversed());
        }
        return grouped;
    }

    private Comparator<TaskSubmission> submissionOrder() {
        return Comparator.comparing(TaskSubmission::getVersionNo, Comparator.nullsFirst(Integer::compareTo))
                .thenComparing(TaskSubmission::getCreatedAt, Comparator.nullsFirst(LocalDateTime::compareTo))
                .thenComparing(TaskSubmission::getId, Comparator.nullsFirst(Long::compareTo));
    }

    Map<Long, String> submitterNames(Iterable<TaskSubmission> submissions) {
        List<Long> userIds = new ArrayList<>();
        for (TaskSubmission submission : submissions) {
            if (submission.getSubmitterId() != null && !userIds.contains(submission.getSubmitterId())) {
                userIds.add(submission.getSubmitterId());
            }
        }
        if (userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (User user : userMapper.selectList(new LambdaQueryWrapper<User>().in(User::getId, userIds))) {
            names.put(user.getId(), user.getNickname() == null ? "" : user.getNickname());
        }
        return names;
    }

    List<Long> currentFileIds(TaskInstance instance) {
        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        if (node == null) {
            return List.of();
        }
        List<TaskFormFieldBO> fields = readFields(node.getMetaSchema());
        if (fields.isEmpty()) {
            return List.of();
        }
        List<Long> fileIds = new ArrayList<>();
        for (TaskSubmission submission : submissionsOf(instance.getId())) {
            TaskFormValuesResultBO values = readValues(fields, submission.getMetadata());
            if (values == null) {
                continue;
            }
            for (TaskFormFieldBO field : fields) {
                Long fileId = fileId(field, values);
                if (fileId != null) {
                    fileIds.add(fileId);
                }
            }
        }
        return fileIds;
    }

    CurrentFile requireCurrentField(TaskInstance instance, String fieldKey, Long fileId) {
        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        if (node == null) {
            throw missing("附件不存在");
        }
        List<TaskFormFieldBO> fields = readFields(node.getMetaSchema());
        if (fields.isEmpty()) {
            throw missing("附件不存在");
        }
        for (TaskSubmission submission : submissionsOf(instance.getId())) {
            TaskFormValuesResultBO values = readValues(fields, submission.getMetadata());
            if (values == null) {
                continue;
            }
            for (TaskFormFieldBO field : fields) {
                if (fieldKey.equals(field.key()) && fileId.equals(fileId(field, values))) {
                    return new CurrentFile(field, node.getName(), submission.getVersionNo());
                }
            }
        }
        throw missing("附件不存在");
    }

    List<PendingFile> pendingFiles(List<OrgFileTypeItemBO> items, Long orgId, Long baseTaskId) {
        List<Long> itemIds = items.stream().map(OrgFileTypeItemBO::getItemId).toList();
        Map<Long, List<ItemTaskNode>> nodesByItem = new HashMap<>();
        for (ItemTaskNode node : itemTaskNodeMapper.selectList(new LambdaQueryWrapper<ItemTaskNode>()
                .in(ItemTaskNode::getItemId, itemIds)
                .orderByAsc(ItemTaskNode::getSort)
                .orderByAsc(ItemTaskNode::getParallelSort)
                .orderByAsc(ItemTaskNode::getId))) {
            if (sameTask(node, baseTaskId)) {
                nodesByItem.computeIfAbsent(node.getItemId(), key -> new ArrayList<>()).add(node);
            }
        }
        Map<Long, List<TaskInstance>> instancesByNode = new HashMap<>();
        for (TaskInstance instance : taskInstanceMapper.selectList(new LambdaQueryWrapper<TaskInstance>()
                .in(TaskInstance::getItemId, itemIds)
                .orderByAsc(TaskInstance::getId))) {
            instancesByNode.computeIfAbsent(instance.getItemTaskNodeId(), key -> new ArrayList<>()).add(instance);
        }
        List<TaskSubmission> submissions = taskSubmissionMapper.selectList(new LambdaQueryWrapper<TaskSubmission>()
                .in(TaskSubmission::getItemId, itemIds)
                .in(TaskSubmission::getStatus, LISTED_STATUSES));
        Map<Long, List<TaskSubmission>> versions = versionsByInstance(submissions);
        Map<Long, String> nicknames = submitterNames(submissions);
        List<Long> fileIds = new ArrayList<>();
        List<PendingFile> pending = new ArrayList<>();
        for (OrgFileTypeItemBO item : items) {
            String subtitle = fileSubtitle(item, baseTaskId);
            for (ItemTaskNode node : nodesByItem.getOrDefault(item.getItemId(), List.of())) {
                for (TaskInstance instance : instancesByNode.getOrDefault(node.getId(), List.of())) {
                    for (TaskSubmission submission : versions.getOrDefault(instance.getId(), List.of())) {
                        addSubmissionFiles(node, instance, submission,
                                nicknames.getOrDefault(submission.getSubmitterId(), ""), subtitle,
                                item.getProjectTitle(), item.getItemTitle(), fileIds, pending);
                    }
                }
            }
        }
        Set<Long> deprecatedIds = resourceDeprecationService.deprecatedIds(fileIds);
        if (deprecatedIds.isEmpty()) {
            return pending;
        }
        return pending.stream().filter(file -> !deprecatedIds.contains(file.fileId())).toList();
    }

    private static boolean sameTask(ItemTaskNode node, Long baseTaskId) {
        return baseTaskId == null || baseTaskId.equals(node.getBaseTaskId());
    }

    private static String fileSubtitle(OrgFileTypeItemBO item, Long baseTaskId) {
        if (baseTaskId == null) {
            return item.getProjectTitle() + " · " + item.getItemTitle();
        }
        return item.getItemTitle();
    }

    private void addSubmissionFiles(
            ItemTaskNode node,
            TaskInstance instance,
            TaskSubmission submission,
            String submitterName,
            String subtitle,
            String projectTitle,
            String itemTitle,
            List<Long> fileIds,
            List<PendingFile> pending) {
        List<TaskFormFieldBO> fields = readFields(node.getMetaSchema());
        TaskFormValuesResultBO values = fields == null
                ? null : readValues(fields, submission.getMetadata());
        if (fields == null || values == null) {
            return;
        }
        for (TaskFormFieldBO field : fields) {
            Long fileId = fileId(field, values);
            if (fileId == null) {
                continue;
            }
            fileIds.add(fileId);
            pending.add(new PendingFile(
                    node, instance, submission, field, fileId, submitterName, subtitle,
                    projectTitle, itemTitle));
        }
    }

    OrgFileEntryResultBO fileEntry(
            ItemTaskNode node,
            TaskInstance instance,
            TaskSubmission submission,
            TaskFormFieldBO field,
            Long fileId,
            ActivatedResourceResultBO resource,
            String submitterName) {
        boolean available = resource != null;
        return OrgFileEntryResultBO.builder()
                .id(instance.getId() + ":" + submission.getId() + ":" + field.key())
                .kind(OrgFileEntryKind.FILE)
                .name(available ? resource.fileName() : field.label())
                .taskInstanceId(instance.getId())
                .taskName(node.getName())
                .fieldKey(field.key())
                .fieldLabel(field.label())
                .fileId(fileId)
                .fileSize(available ? resource.fileSize() : null)
                .fileMime(available ? resource.fileMime() : null)
                .availability(available ? AVAILABLE : UNAVAILABLE)
                .submitterName(submitterName)
                .submittedAt(submission.getCreatedAt())
                .versionNo(submission.getVersionNo())
                .build();
    }

    Long fileId(TaskFormFieldBO field, TaskFormValuesResultBO values) {
        if (!"file".equals(field.type())) {
            return null;
        }
        Object value = values.values().get(field.key());
        if (!(value instanceof Map<?, ?> file) || !(file.get("fileId") instanceof String text)) {
            return null;
        }
        try {
            return taskFormService.parseFileId(text);
        } catch (AppException exception) {
            return null;
        }
    }

    List<TaskFormFieldBO> readFields(String schema) {
        if (schema == null || schema.isBlank()) {
            return List.of();
        }
        try {
            return taskFormService.parseFields(schema);
        } catch (AppException exception) {
            return List.of();
        }
    }

    TaskFormValuesResultBO readValues(List<TaskFormFieldBO> fields, String metadata) {
        if (metadata == null || metadata.isBlank()) {
            return null;
        }
        try {
            return taskFormService.parseValues(fields, metadata);
        } catch (AppException exception) {
            return null;
        }
    }
}
