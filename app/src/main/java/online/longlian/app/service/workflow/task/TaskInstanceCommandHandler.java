package online.longlian.app.service.workflow.task;

import online.longlian.app.service.organization.MemberSubmissionStatisticsService;
import online.longlian.app.service.workflow.task.stage.StageUnlockPolicy;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.common.ActivatedResourceResultBO;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.app.pojo.bo.common.TaskFormValuesResultBO;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceSubmitResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceRejectResultBO;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.pojo.bo.common.ResourceBindBatchParamsBO;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.common.enumeration.TaskInstanceStatus;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 任务实例状态流转的处理器。
 * <p>
 * 承接接取/放弃/提交/重置/打回操作中的：状态前置校验、操作权限校验、乐观锁条件更新
 */
@Component
@RequiredArgsConstructor
class TaskInstanceCommandHandler {

    private static final TypeReference<Map<String, Object>> DRAFT_VALUES_TYPE = new TypeReference<>() {
    };

    private final TaskInstanceMapper taskInstanceMapper;
    private final TaskSubmissionMapper taskSubmissionMapper;
    private final ItemTaskNodeMapper itemTaskNodeMapper;
    private final MemberSubmissionStatisticsService memberSubmissionStatisticsService;
    private final Clock clock;
    private final TaskFormService taskFormService;
    private final ResourceService resourceService;
    private final ObjectMapper objectMapper;

    /**
     * 校验任务当前是否处于可接取状态（只读前置校验，不加行锁）。
     */
    public void validateClaimable(TaskInstance instance) {
        if (instance.getStatus() != TaskInstanceStatus.PENDING) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该任务不可接取");
        }
    }

    /**
     * 接取任务：PENDING -> CLAIMED，归属操作人。
     */
    public void claim(TaskInstance instance, Long userId) {
        validateClaimable(instance);
        LocalDateTime now = LocalDateTime.now(clock);

        int updated = taskInstanceMapper.update(null,
                new LambdaUpdateWrapper<TaskInstance>()
                        .eq(TaskInstance::getId, instance.getId())
                        .eq(TaskInstance::getRevision, instance.getRevision())
                        .setSql("revision = revision + 1")
                        .eq(TaskInstance::getStatus, TaskInstanceStatus.PENDING)
                        .set(TaskInstance::getAssigneeId, userId)
                        .set(TaskInstance::getStatus, TaskInstanceStatus.CLAIMED)
                        .set(TaskInstance::getClaimedAt, now)
                        .set(TaskInstance::getUpdatedAt, now));
        requireUpdated(updated);
    }

    /**
     * 校验任务当前是否处于可分配状态（只读前置校验，不加行锁）。
     */
    public void validateAssignable(TaskInstance instance, String expectedRevision) {
        requireRevision(instance, expectedRevision);
        if (instance.getStatus() != TaskInstanceStatus.PENDING || instance.getAssigneeId() != null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该任务不可分配");
        }
    }

    /**
     * 负责人分配：PENDING -> CLAIMED，归属指定组员。组员不参与本次操作。
     */
    public void assign(TaskInstance instance, Long assigneeId, String expectedRevision) {
        validateAssignable(instance, expectedRevision);
        LocalDateTime now = LocalDateTime.now(clock);
        int updated = taskInstanceMapper.update(null,
                new LambdaUpdateWrapper<TaskInstance>()
                        .eq(TaskInstance::getId, instance.getId())
                        .eq(TaskInstance::getRevision, instance.getRevision())
                        .eq(TaskInstance::getStatus, TaskInstanceStatus.PENDING)
                        .isNull(TaskInstance::getAssigneeId)
                        .setSql("revision = revision + 1")
                        .set(TaskInstance::getAssigneeId, assigneeId)
                        .set(TaskInstance::getStatus, TaskInstanceStatus.CLAIMED)
                        .set(TaskInstance::getClaimedAt, now)
                        .set(TaskInstance::getUpdatedAt, now));
        requireUpdated(updated);
    }


    /**
     * 版本号取实例内已有最大版本号 +1；首次提交为 1。
     * 并发由状态机乐观锁和 {@code uk_task_submission_version} 唯一键共同约束。
     */
    private Integer nextVersionNo(Long taskInstanceId) {
        TaskSubmission last = taskSubmissionMapper.selectOne(
                new LambdaQueryWrapper<TaskSubmission>()
                        .select(TaskSubmission::getVersionNo)
                        .eq(TaskSubmission::getTaskInstanceId, taskInstanceId)
                        .orderByDesc(TaskSubmission::getVersionNo)
                        .last("LIMIT 1"));
        return last == null || last.getVersionNo() == null ? 1 : last.getVersionNo() + 1;
    }

    /**
     * 提交任务：CLAIMED -> COMPLETED，生成提交记录并累加成员提交计数。
     * 前置阶段未完成时在绑定附件和改状态之前拒绝。
     */
    public TaskInstanceSubmitResultBO submit(TaskInstance instance, Long userId, Long orgId,
                                             Map<String, Object> values, String handoverNote) {
        if (instance.getStatus() != TaskInstanceStatus.CLAIMED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该任务不可提交");
        }
        requireAssignee(instance, userId, "仅接取人可提交任务");
        ItemTaskNode node = requireNode(instance);
        List<ItemStageNodeStatusBO> beforeNodes = requirePreviousStagesCompleted(instance, node);
        LocalDateTime now = LocalDateTime.now(clock);
        return completeSubmission(instance, node, beforeNodes, userId, userId, orgId, values,
                normalizeHandoverNote(handoverNote), now, now, TaskInstanceStatus.CLAIMED, false);
    }

    /** 暂存写在任务实例上。再次暂存覆盖内容，不产生提交版本。附件直接属于该任务。 */
    public Long saveDraft(TaskInstance instance, Long userId, Long orgId,
                          Map<String, Object> values, String handoverNote) {
        if (instance.getStatus() != TaskInstanceStatus.CLAIMED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该任务不可暂存");
        }
        requireAssignee(instance, userId, "仅接取人可暂存任务");
        ItemTaskNode node = requireNode(instance);
        List<TaskFormFieldBO> fields = taskFormService.parseFields(node.getMetaSchema());
        TaskFormValuesResultBO validated = taskFormService.validateDraftValues(fields, values);
        LocalDateTime now = LocalDateTime.now(clock);
        requireUpdated(taskInstanceMapper.update(null, new LambdaUpdateWrapper<TaskInstance>()
                .eq(TaskInstance::getId, instance.getId())
                .eq(TaskInstance::getStatus, TaskInstanceStatus.CLAIMED)
                .eq(TaskInstance::getAssigneeId, userId)
                .set(TaskInstance::getDraftMetadata, validated.serialize())
                .set(TaskInstance::getDraftHandoverNote, normalizeHandoverNote(handoverNote))
                .set(TaskInstance::getDraftUpdatedAt, now)));
        List<Long> addedFileIds = filterUnboundFileIds(
                instance, fields, orgId, userId, validated.resourceIds());
        resourceService.bindBizResources(ResourceBindBatchParamsBO.builder()
                .resourceIds(addedFileIds).bizType("task_submit").bizId(instance.getId())
                .orgId(orgId).creatorId(userId).build());
        return instance.getId();
    }

    /** 用任务实例上的暂存新建一条正式提交，然后清空暂存。附件已经挂在任务上。 */
    public TaskInstanceSubmitResultBO submitDraft(TaskInstance instance, Long userId, Long orgId) {
        if (instance.getStatus() != TaskInstanceStatus.CLAIMED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该任务不可提交");
        }
        requireAssignee(instance, userId, "仅接取人可提交任务");
        ItemTaskNode node = requireNode(instance);
        List<ItemStageNodeStatusBO> beforeNodes = requirePreviousStagesCompleted(instance, node);
        if (instance.getDraftMetadata() == null || instance.getDraftMetadata().isBlank()) {
            throw new AppException(ResultCode.OPERATION_FAIL, "没有可提交的暂存");
        }
        List<TaskFormFieldBO> fields = taskFormService.parseFields(node.getMetaSchema());
        TaskFormValuesResultBO validated = taskFormService.parseValues(fields, instance.getDraftMetadata());
        LocalDateTime now = LocalDateTime.now(clock);
        markSubmitted(instance, userId, now, now, TaskInstanceStatus.CLAIMED, false);
        TaskSubmission submission = insertSubmission(instance, userId, validated.serialize(),
                normalizeHandoverNote(instance.getDraftHandoverNote()), now, now);
        clearDraft(instance);
        memberSubmissionStatisticsService.incrementSubmitCount(userId, instance.getProjectId());
        return new TaskInstanceSubmitResultBO(submission.getId(), now, beforeNodes,
                buildSubmittedFormFields(fields, validated, instance.getId(), orgId));
    }

    public void discardDraft(TaskInstance instance) {
        clearDraft(instance);
    }

    /**
     * 仅允许复用当前任务实例暂存草稿的文件字段中已记录、且数据库核实归属当前操作人并已激活的附件；
     * 重置后的旧提交附件不在草稿中，仍交由 bindBizResources 拒绝。
     */
    private List<Long> filterUnboundFileIds(TaskInstance instance, List<TaskFormFieldBO> fields,
                                            Long orgId, Long resourceOwnerId, List<Long> resourceIds) {
        if (resourceIds == null || resourceIds.isEmpty()) {
            return List.of();
        }
        Set<Long> draftFileIds = extractDraftFileIds(fields, instance.getDraftMetadata());
        List<Long> reusedCandidates = resourceIds.stream().filter(draftFileIds::contains).toList();
        if (reusedCandidates.isEmpty()) {
            return resourceIds;
        }
        Set<Long> alreadyBound = resourceService.findActivatedIdsForCreator(
                "task_submit", instance.getId(), orgId, resourceOwnerId, reusedCandidates);
        if (alreadyBound == null || alreadyBound.isEmpty()) {
            return resourceIds;
        }
        return resourceIds.stream().filter(id -> !alreadyBound.contains(id)).toList();
    }

    private Set<Long> extractDraftFileIds(List<TaskFormFieldBO> fields, String draftMetadata) {
        if (draftMetadata == null || draftMetadata.isBlank()) {
            return Set.of();
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(draftMetadata);
        } catch (JsonProcessingException ignored) {
            return Set.of();
        }
        if (root == null || !root.isObject()) {
            return Set.of();
        }
        Set<Long> ids = new HashSet<>();
        for (TaskFormFieldBO field : fields) {
            if ("file".equals(field.type())) {
                parseDraftFileId(root.get(field.key())).ifPresent(ids::add);
            }
        }
        return ids;
    }

    private static Optional<Long> parseDraftFileId(JsonNode fieldNode) {
        if (fieldNode == null || !fieldNode.isObject()) {
            return Optional.empty();
        }
        JsonNode fileId = fieldNode.get("fileId");
        if (fileId == null || !fileId.isTextual()) {
            return Optional.empty();
        }
        String text = fileId.asText();
        if (text.isEmpty() || text.length() > 19 || !text.chars().allMatch(Character::isDigit)) {
            return Optional.empty();
        }
        return Optional.of(Long.valueOf(text));
    }

    /** 没有暂存、空内容或存的是 JSON null 时返回空对象，不当成读取失败。 */
    public Map<String, Object> readDraftValues(TaskInstance instance) {
        String metadata = instance.getDraftMetadata();
        if (metadata == null || metadata.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            JsonNode root = objectMapper.readTree(metadata);
            if (root == null || !root.isObject()) {
                return new LinkedHashMap<>();
            }
            return objectMapper.convertValue(root, DRAFT_VALUES_TYPE);
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            return new LinkedHashMap<>();
        }
    }

    /** 清空任务上的暂存。不再引用的附件由弃置任务处理，这里不直接标为弃置。 */
    private void clearDraft(TaskInstance instance) {
        if ((instance.getDraftMetadata() == null || instance.getDraftMetadata().isBlank())
                && (instance.getDraftHandoverNote() == null || instance.getDraftHandoverNote().isBlank())
                && instance.getDraftUpdatedAt() == null) {
            return;
        }
        taskInstanceMapper.update(null, new LambdaUpdateWrapper<TaskInstance>()
                .eq(TaskInstance::getId, instance.getId())
                .set(TaskInstance::getDraftMetadata, null)
                .set(TaskInstance::getDraftHandoverNote, null)
                .set(TaskInstance::getDraftUpdatedAt, null));
    }

    /**
     * 代提交：PENDING → COMPLETED，不经过接取。
     * 提交记录和任务时间归指定组员，且使用调用方设定的提交时间；附件仍由实际操作人绑定。
     */
    public TaskInstanceSubmitResultBO proxySubmit(TaskInstance instance, Long assigneeId, Long orgId,
                                                  Long operatorId, Map<String, Object> values,
                                                  String handoverNote, LocalDateTime submittedAt,
                                                  String expectedRevision) {
        if (instance.getStatus() == TaskInstanceStatus.CLAIMED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该任务已接取，不能代提交");
        }
        if (instance.getStatus() != TaskInstanceStatus.PENDING) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该任务已提交，不能代提交");
        }
        requireRevision(instance, expectedRevision);
        LocalDateTime now = LocalDateTime.now(clock);
        if (submittedAt.isAfter(now)) {
            throw new AppException(ResultCode.PARAM_ERROR, "提交时间不能晚于当前时间");
        }
        ItemTaskNode node = requireNode(instance);
        List<ItemStageNodeStatusBO> beforeNodes = requirePreviousStagesCompleted(instance, node);
        return completeSubmission(instance, node, beforeNodes, assigneeId, operatorId, orgId, values,
                normalizeHandoverNote(handoverNote), submittedAt, now, TaskInstanceStatus.PENDING, true);
    }

    /**
     * 两条提交入口共用的完成动作：校验表单、绑定附件、推进状态、写入提交记录并累加计数。
     * 代提交额外把执行人改成归属组员，并把接取时间写成设定的提交时间。
     */
    private TaskInstanceSubmitResultBO completeSubmission(TaskInstance instance, ItemTaskNode node,
                                                          List<ItemStageNodeStatusBO> beforeNodes,
                                                          Long submitterId, Long resourceOwnerId, Long orgId,
                                                          Map<String, Object> values, String handoverNote,
                                                          LocalDateTime submittedAt, LocalDateTime updatedAt,
                                                          TaskInstanceStatus requiredStatus,
                                                          boolean claimAndAssign) {
        List<TaskFormFieldBO> fields = taskFormService.parseFields(node.getMetaSchema());
        TaskFormValuesResultBO validated = taskFormService.validateValues(fields, values);
        List<Long> unboundFileIds = filterUnboundFileIds(
                instance, fields, orgId, resourceOwnerId, validated.resourceIds());
        resourceService.bindBizResources(ResourceBindBatchParamsBO.builder()
                .resourceIds(unboundFileIds)
                .bizType("task_submit")
                .bizId(instance.getId())
                .orgId(orgId)
                .creatorId(resourceOwnerId)
                .build());
        markSubmitted(instance, submitterId, submittedAt, updatedAt, requiredStatus, claimAndAssign);
        TaskSubmission submission = insertSubmission(
                instance, submitterId, validated.serialize(), handoverNote, submittedAt, updatedAt);
        clearDraft(instance);
        if (claimAndAssign) {
            memberSubmissionStatisticsService.incrementSubmitCount(submitterId, instance.getProjectId(), submittedAt);
        } else {
            memberSubmissionStatisticsService.incrementSubmitCount(submitterId, instance.getProjectId());
        }
        return new TaskInstanceSubmitResultBO(submission.getId(),
                claimAndAssign ? updatedAt : submission.getCreatedAt(), beforeNodes,
                buildSubmittedFormFields(fields, validated, instance.getId(), orgId));
    }

    private List<Map<String, Object>> buildSubmittedFormFields(List<TaskFormFieldBO> fields,
                                                               TaskFormValuesResultBO validated,
                                                               Long taskId,
                                                               Long orgId) {
        if (fields.isEmpty()) {
            return List.of();
        }
        Map<Long, ActivatedResourceResultBO> resources = validated.resourceIds().isEmpty()
                ? Map.of()
                : resourceService.findActivated("task_submit", taskId, orgId, validated.resourceIds());
        List<Map<String, Object>> result = new ArrayList<>(fields.size());
        for (TaskFormFieldBO field : fields) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("key", field.key());
            entry.put("label", field.label());
            entry.put("type", field.type());
            Object value = validated.values().get(field.key());
            if ("file".equals(field.type())) {
                entry.put("file", buildSubmittedFileRef(value, resources));
            } else {
                entry.put("value", value);
            }
            result.add(entry);
        }
        return result;
    }

    private Map<String, Object> buildSubmittedFileRef(Object value, Map<Long, ActivatedResourceResultBO> resources) {
        if (!(value instanceof Map<?, ?> fileMap) || !(fileMap.get("fileId") instanceof String fileIdStr)) {
            return null;
        }
        Long fileId = taskFormService.parseFileId(fileIdStr);
        ActivatedResourceResultBO resource = resources.get(fileId);
        Map<String, Object> fileInfo = new LinkedHashMap<>();
        fileInfo.put("fileId", fileIdStr);
        fileInfo.put("fileName", resource != null ? resource.fileName() : null);
        return fileInfo;
    }

    private String normalizeHandoverNote(String handoverNote) {
        if (handoverNote == null) {
            return null;
        }
        String trimmed = handoverNote.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private TaskSubmission insertSubmission(TaskInstance instance, Long submitterId, String metadata,
                                            String handoverNote, LocalDateTime submittedAt, LocalDateTime updatedAt) {
        TaskSubmission submission = TaskSubmission.builder()
                .projectId(instance.getProjectId())
                .itemId(instance.getItemId())
                .taskInstanceId(instance.getId())
                .itemTaskNodeId(instance.getItemTaskNodeId())
                .submitterId(submitterId)
                .versionNo(nextVersionNo(instance.getId()))
                .metadata(metadata)
                .handoverNote(handoverNote)
                .status(TaskSubmissionStatus.SUBMITTED)
                .createdAt(submittedAt)
                .updatedAt(updatedAt)
                .build();
        taskSubmissionMapper.insert(submission);
        return submission;
    }

    /** 把任务推进到已提交。代提交同时写入归属组员和接取时间。 */
    private void markSubmitted(TaskInstance instance, Long submitterId, LocalDateTime submittedAt,
                               LocalDateTime updatedAt, TaskInstanceStatus requiredStatus,
                               boolean claimAndAssign) {
        LambdaUpdateWrapper<TaskInstance> update = new LambdaUpdateWrapper<TaskInstance>()
                .eq(TaskInstance::getId, instance.getId())
                .eq(TaskInstance::getRevision, instance.getRevision())
                .setSql("revision = revision + 1")
                .eq(TaskInstance::getStatus, requiredStatus);
        if (!claimAndAssign) {
            update.eq(TaskInstance::getAssigneeId, submitterId);
        }
        update.set(TaskInstance::getStatus, TaskInstanceStatus.COMPLETED)
                .set(TaskInstance::getSubmittedAt, submittedAt)
                .set(TaskInstance::getCompletedAt, submittedAt)
                .set(TaskInstance::getUpdatedAt, updatedAt);
        if (claimAndAssign) {
            update.set(TaskInstance::getAssigneeId, submitterId)
                    .set(TaskInstance::getClaimedAt, submittedAt);
        }
        requireUpdated(taskInstanceMapper.update(null, update));
    }

    private ItemTaskNode requireNode(TaskInstance instance) {
        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        if (node == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务节点不存在");
        }
        return node;
    }

    /**
     * 重置任务：COMPLETED -> CLAIMED，提交记录标记 RESET 并回退成员提交计数。
     */
    public void reset(TaskInstance instance, Long userId) {
        if (instance.getStatus() != TaskInstanceStatus.COMPLETED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该任务不可重置");
        }
        requireAssignee(instance, userId, "仅接取人可重置任务");

        LocalDateTime now = LocalDateTime.now(clock);

        int updated = taskInstanceMapper.update(null,
                new LambdaUpdateWrapper<TaskInstance>()
                        .eq(TaskInstance::getId, instance.getId())
                        .eq(TaskInstance::getRevision, instance.getRevision())
                        .setSql("revision = revision + 1")
                        .eq(TaskInstance::getStatus, TaskInstanceStatus.COMPLETED)
                        .eq(TaskInstance::getAssigneeId, userId)
                        .set(TaskInstance::getStatus, TaskInstanceStatus.CLAIMED)
                        .set(TaskInstance::getSubmittedAt, null)
                        .set(TaskInstance::getCompletedAt, null)
                        .set(TaskInstance::getUpdatedAt, now));
        requireUpdated(updated);

        taskSubmissionMapper.update(null,
                new LambdaUpdateWrapper<TaskSubmission>()
                        .eq(TaskSubmission::getTaskInstanceId, instance.getId())
                        .eq(TaskSubmission::getStatus, TaskSubmissionStatus.SUBMITTED)
                        .set(TaskSubmission::getStatus, TaskSubmissionStatus.RESET)
                        .set(TaskSubmission::getUpdatedAt, now));

        memberSubmissionStatisticsService.revertSubmitCount(userId, instance.getProjectId());
    }


    /** 只取消目标槽位，不删除历史提交，也不改变企划成员关系。 */
    public void abandon(TaskInstance instance, Long userId, boolean projectCreator,
                        String expectedRevision) {
        requireRevision(instance, expectedRevision);
        if (instance.getStatus() != TaskInstanceStatus.CLAIMED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该任务不可放弃");
        }
        if (!userId.equals(instance.getAssigneeId()) && !projectCreator) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "仅接取人、企划负责人或具备企划代管权限的成员可放弃任务");
        }
        requireNoCompletedLaterStage(instance);
        int updated = taskInstanceMapper.update(null,
                new LambdaUpdateWrapper<TaskInstance>()
                        .eq(TaskInstance::getId, instance.getId())
                        .eq(TaskInstance::getRevision, instance.getRevision())
                        .eq(TaskInstance::getStatus, TaskInstanceStatus.CLAIMED)
                        .setSql("revision = revision + 1")
                        .set(TaskInstance::getStatus, TaskInstanceStatus.PENDING)
                        .set(TaskInstance::getAssigneeId, null)
                        .set(TaskInstance::getClaimedAt, null)
                        .set(TaskInstance::getUpdatedAt, LocalDateTime.now(clock)));
        requireUpdated(updated);
    }

    /** 当前有效提交精确打回一次；保留原接取人、接取时间及所有成果历史。 */
    public TaskInstanceRejectResultBO reject(TaskInstance instance, Long userId, boolean projectCreator,
                                             String expectedRevision, String reviewComment) {
        requireRevision(instance, expectedRevision);
        if (instance.getStatus() != TaskInstanceStatus.COMPLETED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该任务不可打回");
        }
        if (!projectCreator && !isNextStageExecutor(instance, userId)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "仅企划负责人、具备企划代管权限的成员或下一阶段执行人可打回该任务");
        }
        requireNoCompletedLaterStage(instance);
        List<TaskSubmission> currentSubmissions = taskSubmissionMapper.selectList(
                new LambdaQueryWrapper<TaskSubmission>()
                        .eq(TaskSubmission::getTaskInstanceId, instance.getId())
                        .eq(TaskSubmission::getStatus, TaskSubmissionStatus.SUBMITTED));
        if (currentSubmissions.size() != 1) {
            throw new AppException(ResultCode.OPERATION_FAIL, "当前提交状态异常，请刷新后重试");
        }
        TaskSubmission currentSubmission = currentSubmissions.get(0);
        LocalDateTime now = LocalDateTime.now(clock);
        int updated = taskInstanceMapper.update(null,
                new LambdaUpdateWrapper<TaskInstance>()
                        .eq(TaskInstance::getId, instance.getId())
                        .eq(TaskInstance::getRevision, instance.getRevision())
                        .eq(TaskInstance::getStatus, TaskInstanceStatus.COMPLETED)
                        .setSql("revision = revision + 1")
                        .set(TaskInstance::getStatus, TaskInstanceStatus.CLAIMED)
                        .set(TaskInstance::getSubmittedAt, null)
                        .set(TaskInstance::getCompletedAt, null)
                        .set(TaskInstance::getUpdatedAt, now));
        requireUpdated(updated);

        int submissionUpdated = taskSubmissionMapper.update(null,
                new LambdaUpdateWrapper<TaskSubmission>()
                        .eq(TaskSubmission::getId, currentSubmission.getId())
                        .eq(TaskSubmission::getTaskInstanceId, instance.getId())
                        .eq(TaskSubmission::getStatus, TaskSubmissionStatus.SUBMITTED)
                        .set(TaskSubmission::getStatus, TaskSubmissionStatus.REJECTED)
                        .set(TaskSubmission::getReviewerId, userId)
                        .set(TaskSubmission::getReviewedAt, now)
                        .set(TaskSubmission::getReviewComment, reviewComment)
                        .set(TaskSubmission::getUpdatedAt, now));
        if (submissionUpdated != 1) {
            throw new AppException(ResultCode.OPERATION_FAIL, "当前提交状态已变更，请刷新后重试");
        }
        memberSubmissionStatisticsService.revertSubmitCount(currentSubmission.getSubmitterId(), instance.getProjectId());
        return new TaskInstanceRejectResultBO(currentSubmission.getId(), now);
    }

    private void requireRevision(TaskInstance instance, String expectedRevision) {
        if (!instance.getRevision().toString().equals(expectedRevision)) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该任务状态已变更，请刷新后重试");
        }
    }

    private void requireNoCompletedLaterStage(TaskInstance instance) {
        ItemTaskNode currentNode = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        if (currentNode == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务节点不存在");
        }
        // 同 item 可有多个任务流，禁止遗漏较后 sort；同 sort 的其他并行槽不受影响。
        List<ItemTaskNode> laterNodes = itemTaskNodeMapper.selectList(
                new LambdaQueryWrapper<ItemTaskNode>()
                        .select(ItemTaskNode::getId)
                        .eq(ItemTaskNode::getItemId, instance.getItemId())
                        .gt(ItemTaskNode::getSort, currentNode.getSort()));
        if (laterNodes.isEmpty()) {
            return;
        }
        Long completed = taskInstanceMapper.selectCount(new LambdaQueryWrapper<TaskInstance>()
                .eq(TaskInstance::getItemId, instance.getItemId())
                .in(TaskInstance::getItemTaskNodeId, laterNodes.stream().map(ItemTaskNode::getId).toList())
                .eq(TaskInstance::getStatus, TaskInstanceStatus.COMPLETED));
        if (completed != null && completed > 0) {
            throw new AppException(ResultCode.OPERATION_FAIL, "后续阶段已有完成任务，不可放弃或打回");
        }
    }

    /**
     * 同一项目中 sort 更小的节点必须全部完成；同一阶段的其他并行槽不拦截。
     * 接取和放弃不调用：后续阶段可以提前接取，前置未完成只拒绝提交。
     */
    private List<ItemStageNodeStatusBO> requirePreviousStagesCompleted(TaskInstance instance, ItemTaskNode node) {
        List<ItemStageNodeStatusBO> itemNodes = taskInstanceMapper.selectItemStageNodeStatuses(
                List.of(instance.getItemId()));
        if (!StageUnlockPolicy.isUnlocked(node.getSort(), itemNodes)) {
            throw new AppException(ResultCode.OPERATION_FAIL, "请先完成前置阶段");
        }
        return itemNodes;
    }

    private void requireAssignee(TaskInstance instance, Long userId, String message) {
        if (!userId.equals(instance.getAssigneeId())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, message);
        }
    }

    private void requireUpdated(int updated) {
        if (updated == 0) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该任务状态已变更，请刷新后重试");
        }
    }

    /**
     * 判断 userId 是否为「下一阶段执行人」
     */
    private boolean isNextStageExecutor(TaskInstance instance, Long userId) {
        ItemTaskNode currentNode = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        if (currentNode == null) {
            return false;
        }

        List<ItemTaskNode> laterNodes = itemTaskNodeMapper.selectList(
                new LambdaQueryWrapper<ItemTaskNode>()
                        .eq(ItemTaskNode::getItemTaskFlowId, instance.getTaskFlowId())
                        .gt(ItemTaskNode::getSort, currentNode.getSort())
                        .orderByAsc(ItemTaskNode::getSort));
        if (laterNodes.isEmpty()) {
            return false;
        }

        int nextStageSort = laterNodes.get(0).getSort();
        List<Long> nextStageNodeIds = laterNodes.stream()
                .filter(node -> node.getSort() == nextStageSort)
                .map(ItemTaskNode::getId)
                .toList();

        Long claimedCount = taskInstanceMapper.selectCount(
                new LambdaQueryWrapper<TaskInstance>()
                        .in(TaskInstance::getItemTaskNodeId, nextStageNodeIds)
                        .eq(TaskInstance::getAssigneeId, userId));
        return claimedCount != null && claimedCount > 0;
    }
}
