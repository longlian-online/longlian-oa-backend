package online.longlian.app.service.workflow.task;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;

import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.common.TaskFormValuesResultBO;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadResultBO;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskAttachmentResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskHandoverNoteResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionResultBO;

import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.app.pojo.bo.workflow.task.ItemTaskInstanceResultBO;
import online.longlian.app.infra.storage.ImageResizePreset;
import online.longlian.app.infra.storage.ResourceService;
import org.springframework.stereotype.Component;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import java.util.Collections;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class TaskInstanceAssembler {

    private final UserMapper userMapper;
    private final ResourceService resourceService;
    private final TaskFormService taskFormService;
    private final TaskAttachmentPresenter taskAttachmentPresenter;
    private final OrganizationMembershipService organizationMembershipService;

    public ProjectAttachmentDownloadResultBO downloadAttachment(Long taskId, Long orgId, Long fileId) {
        return taskAttachmentPresenter.download(taskId, orgId, fileId);
    }

    public List<ItemTaskInstanceResultBO> assembleInstances(
            Long orgId, List<TaskInstance> instances, Map<Long, ItemTaskNode> nodeMap) {
        if (instances.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> assigneeIds = instances.stream()
                .map(TaskInstance::getAssigneeId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<Long, User> userMap = assigneeIds.isEmpty()
                ? Collections.emptyMap()
                : userMapper.selectBatchIds(assigneeIds).stream()
                        .collect(Collectors.toMap(User::getId, Function.identity()));

        Map<Long, String> staffNameMap = assigneeIds.isEmpty()
                ? Collections.emptyMap()
                : organizationMembershipService.getStaffNameMap(orgId, assigneeIds);

        List<Long> avatarFileIds = userMap.values().stream()
                .map(User::getAvatarFileId).filter(id -> id != null && id > 0).distinct().toList();
        Map<Long, String> avatarUrlMap = avatarFileIds.isEmpty()
                ? Collections.emptyMap()
                : ImageResizePreset.AVATAR.apply(resourceService.getResourceReadUrls(avatarFileIds));

        return instances.stream()
                .map(instance -> {
                    ItemTaskInstanceResultBO.ItemTaskInstanceResultBOBuilder builder = ItemTaskInstanceResultBO.builder()
                            .id(instance.getId())
                            .status(instance.getStatus())
                            .revision(instance.getRevision().toString())
                            .createdAt(instance.getCreatedAt())
                            .completedAt(instance.getCompletedAt());

                    ItemTaskNode node = nodeMap.get(instance.getItemTaskNodeId());
                    if (node != null) {
                        builder.name(node.getName())
                                .sort(node.getSort())
                                .parallelSort(node.getParallelSort());
                    }

                    if (instance.getAssigneeId() != null) {
                        builder.assigneeId(instance.getAssigneeId())
                                .assigneeStaffName(staffNameMap.get(instance.getAssigneeId()));
                        User assignee = userMap.get(instance.getAssigneeId());
                        if (assignee != null) {
                            builder.assigneeNickname(assignee.getNickname());
                            if (assignee.getAvatarFileId() != null) {
                                builder.assigneeAvatarUrl(avatarUrlMap.get(assignee.getAvatarFileId()));
                            }
                        }
                    }
                    return builder.build();
                })
                .toList();
    }

    public TaskInstanceDetailResultBO assembleDetail(
            TaskInstance instance, ItemTaskNode node, TaskSubmission submission, Long orgId) {
        TaskInstanceDetailResultBO result = new TaskInstanceDetailResultBO();
        TaskInstanceDetailResultBO.TaskAssigneeResultBO assignee = null;
        if (instance.getAssigneeId() != null) {
            User user = userMapper.selectById(instance.getAssigneeId());
            if (user != null) {
                String avatarUrl = user.getAvatarFileId() != null && user.getAvatarFileId() > 0
                        ? ImageResizePreset.AVATAR.apply(resourceService.getResourceReadUrls(List.of(user.getAvatarFileId())))
                            .values().stream().findFirst().orElse(null)
                        : null;
                assignee = new TaskInstanceDetailResultBO.TaskAssigneeResultBO(
                        user.getId().toString(), user.getNickname(), avatarUrl);
            }
        }
        List<TaskFormFieldBO> fields = org.springframework.util.StringUtils.hasText(node.getMetaSchema())
                ? taskFormService.parseFields(node.getMetaSchema())
                : List.of();
        result.setTask(new TaskInstanceDetailResultBO.TaskSummaryResultBO(
                instance.getId().toString(), node.getName(), node.getSort(), instance.getStatus().name(),
                assignee, node.getBaseTaskId(), fields));
        if (submission == null) {
            result.setSubmission(new TaskInstanceDetailResultBO.TaskSubmissionResultBO(
                    "not_submitted", null, List.of()));
            return result;
        }

        TaskFormValuesResultBO validated = taskFormService.parseValues(fields, submission.getMetadata());
        Map<Long, TaskAttachmentResultBO> attachments = taskAttachmentPresenter.present(
                instance.getId(), orgId, validated.resourceIds());
        List<TaskInstanceDetailResultBO.TaskDisplayFieldResultBO> detailFields = displayFields(fields, validated, attachments);
        result.setSubmission(new TaskInstanceDetailResultBO.TaskSubmissionResultBO(
                "submitted", submission.getVersionNo(), submission.getCreatedAt(), detailFields, submission.getHandoverNote()));
        return result;
    }

    /** 按版本记录的字段结构组装任务实例上的暂存。附件挂在任务实例上。 */
    public TaskInstanceDetailResultBO.TaskDraftResultBO assembleDraft(ItemTaskNode node, TaskInstance instance, Long orgId) {
        if (instance.getDraftMetadata() == null || instance.getDraftMetadata().isBlank()) {
            return null;
        }
        List<TaskFormFieldBO> fields = taskFormService.parseFields(node.getMetaSchema());
        try {
            TaskFormValuesResultBO validated =
                    taskFormService.parseDraftValues(fields, instance.getDraftMetadata());
            Map<Long, TaskAttachmentResultBO> attachments = taskAttachmentPresenter.present(
                    instance.getId(), orgId, validated.resourceIds());
            return new TaskInstanceDetailResultBO.TaskDraftResultBO(
                    instance.getDraftUpdatedAt(), displayFields(fields, validated, attachments), false,
                    instance.getDraftHandoverNote());
        } catch (AppException exception) {
            return new TaskInstanceDetailResultBO.TaskDraftResultBO(
                    instance.getDraftUpdatedAt(), List.of(), true, instance.getDraftHandoverNote());
        }
    }

    /** 按表单快照顺序产出展示字段；file 字段挂接已授权附件。 */
    public List<TaskInstanceDetailResultBO.TaskDisplayFieldResultBO> displayFields(
            List<TaskFormFieldBO> fields,
            TaskFormValuesResultBO validated,
            Map<Long, TaskAttachmentResultBO> attachments) {
        List<TaskInstanceDetailResultBO.TaskDisplayFieldResultBO> list = new ArrayList<>(fields.size());
        for (TaskFormFieldBO field : fields) {
            Object value = validated.values().get(field.key());
            if (field.type().equals("file")) {
                TaskAttachmentResultBO file = null;
                if (value != null) {
                    String fileId = (String) ((Map<?, ?>) value).get("fileId");
                    file = attachments.get(taskFormService.parseFileId(fileId));
                }
                list.add(new TaskInstanceDetailResultBO.TaskFileFieldResultBO(field.key(), field.label(), "file", file));
            } else {
                list.add(new TaskInstanceDetailResultBO.TaskTextFieldResultBO(
                        field.key(), field.label(), field.type().equals("textarea") ? "multiline" : "text",
                        value == null ? "未填写" : (String) value));
            }
        }
        return list;
    }

    /** 依次组装每个版本；单个版本存量内容损坏时隔离标记，不影响其它版本展示。 */
    public List<TaskSubmissionVersionResultBO> assembleSubmissionVersions(
            TaskInstance instance, ItemTaskNode node,
            List<TaskSubmission> submissions, Long orgId) {
        if (submissions.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, User> userMap = loadParticipants(submissions);
        Map<Long, String> avatarUrlMap = avatarUrls(userMap.values().stream()
                .map(User::getAvatarFileId).filter(id -> id != null && id > 0).distinct().toList());
        List<TaskFormFieldBO> fields = taskFormService.parseFields(node.getMetaSchema());

        List<TaskFormValuesResultBO> parsedValues = new ArrayList<>(submissions.size());
        Set<Long> allResourceIds = new LinkedHashSet<>();
        for (TaskSubmission submission : submissions) {
            try {
                TaskFormValuesResultBO validated = taskFormService.parseValues(fields, submission.getMetadata());
                parsedValues.add(validated);
                allResourceIds.addAll(validated.resourceIds());
            } catch (AppException exception) {
                parsedValues.add(null);
            }
        }
        Map<Long, TaskAttachmentResultBO> attachments = allResourceIds.isEmpty()
                ? Collections.emptyMap()
                : taskAttachmentPresenter.present(instance.getId(), orgId, List.copyOf(allResourceIds));

        List<TaskSubmissionVersionResultBO> versions = new ArrayList<>(submissions.size());
        for (int i = 0; i < submissions.size(); i++) {
            versions.add(assembleVersion(fields, submissions.get(i), parsedValues.get(i),
                    userMap, avatarUrlMap, attachments));
        }
        return versions;
    }

    private TaskSubmissionVersionResultBO assembleVersion(
            List<TaskFormFieldBO> fields, TaskSubmission submission, TaskFormValuesResultBO validated,
            Map<Long, User> userMap, Map<Long, String> avatarUrlMap,
            Map<Long, TaskAttachmentResultBO> attachments) {
        TaskSubmissionVersionResultBO version = new TaskSubmissionVersionResultBO();
        version.setVersionNo(submission.getVersionNo());
        version.setStatus(submission.getStatus().name());
        version.setSubmittedAt(submission.getCreatedAt());
        version.setSubmitter(participant(submission.getSubmitterId(), userMap, avatarUrlMap));
        version.setHandoverNote(submission.getHandoverNote());
        if (submission.getStatus() == TaskSubmissionStatus.REJECTED) {
            version.setReviewedAt(submission.getReviewedAt());
            version.setReviewer(participant(submission.getReviewerId(), userMap, avatarUrlMap));
            version.setReviewComment(submission.getReviewComment());
        }
        if (validated == null) {
            version.setUnreadable(true);
            version.setFields(Collections.emptyList());
        } else {
            version.setFields(displayFields(fields, validated, attachments));
        }
        return version;
    }

    /** 按上一阶段节点顺序组装带有非空交接备注的最新有效提交。 */
    public List<TaskHandoverNoteResultBO> assembleHandoverNotes(
            List<ItemTaskNode> previousStageNodes,
            List<TaskInstance> previousInstances,
            List<TaskSubmission> submittedRecords) {
        if (previousStageNodes.isEmpty() || previousInstances.isEmpty() || submittedRecords.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, TaskSubmission> latestByInstanceId = new java.util.HashMap<>();
        for (TaskSubmission submission : submittedRecords) {
            if (submission.getHandoverNote() == null || submission.getHandoverNote().isBlank()) {
                continue;
            }
            latestByInstanceId.putIfAbsent(submission.getTaskInstanceId(), submission);
        }
        if (latestByInstanceId.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, List<TaskInstance>> instancesByNodeId = previousInstances.stream()
                .collect(Collectors.groupingBy(TaskInstance::getItemTaskNodeId));
        List<TaskSubmission> effectiveSubmissions = new ArrayList<>(latestByInstanceId.values());
        Map<Long, User> userMap = loadParticipants(effectiveSubmissions);
        Map<Long, String> avatarUrlMap = avatarUrls(userMap.values().stream()
                .map(User::getAvatarFileId).filter(id -> id != null && id > 0).distinct().toList());

        List<TaskHandoverNoteResultBO> notes = new ArrayList<>();
        for (ItemTaskNode node : previousStageNodes) {
            List<TaskInstance> nodeInstances = instancesByNodeId.get(node.getId());
            if (nodeInstances == null) {
                continue;
            }
            for (TaskInstance inst : nodeInstances) {
                TaskSubmission submission = latestByInstanceId.get(inst.getId());
                if (submission == null) {
                    continue;
                }
                notes.add(new TaskHandoverNoteResultBO(
                        inst.getId().toString(),
                        node.getName(),
                        participant(submission.getSubmitterId(), userMap, avatarUrlMap),
                        submission.getCreatedAt(),
                        submission.getHandoverNote().trim()));
            }
        }
        return notes;
    }

    /** 批量加载版本中的提交人与打回人。 */
    private Map<Long, User> loadParticipants(List<TaskSubmission> submissions) {
        Set<Long> userIds = new HashSet<>();
        for (TaskSubmission submission : submissions) {
            userIds.add(submission.getSubmitterId());
            if (submission.getReviewerId() != null) {
                userIds.add(submission.getReviewerId());
            }
        }
        return userIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                        .collect(Collectors.toMap(User::getId, Function.identity()));
    }

    private Map<Long, String> avatarUrls(List<Long> avatarFileIds) {
        if (avatarFileIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return ImageResizePreset.AVATAR.apply(resourceService.getResourceReadUrls(avatarFileIds));
    }

    private TaskSubmissionVersionResultBO.TaskParticipantResultBO participant(
            Long userId, Map<Long, User> userMap, Map<Long, String> avatarUrlMap) {
        if (userId == null) {
            return null;
        }
        User user = userMap.get(userId);
        String avatarUrl = user != null && user.getAvatarFileId() != null && user.getAvatarFileId() > 0
                ? avatarUrlMap.get(user.getAvatarFileId())
                : null;
        return new TaskSubmissionVersionResultBO.TaskParticipantResultBO(userId.toString(),
                user != null ? user.getNickname() : null, avatarUrl);
    }
}
