package online.longlian.app.controller.open;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.app.pojo.bo.workflow.task.TaskAttachmentResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskDraftValuesResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskHandoverNoteResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceOperateParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionsParamsBO;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.vo.open.OpenSubmissionVersionVO;
import online.longlian.app.pojo.vo.open.OpenSubmitFieldVO;
import online.longlian.app.pojo.vo.open.OpenTaskDetailVO;
import online.longlian.app.pojo.vo.open.OpenTaskDraftVO;
import online.longlian.app.pojo.vo.open.OpenTaskHandoverNoteVO;
import online.longlian.app.pojo.vo.open.OpenUserRefVO;
import online.longlian.app.service.workflow.task.TaskInstanceReadSupport;
import online.longlian.app.service.workflow.task.TaskInstanceService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 开放面任务实例查询：复用任务域服务与只读支撑，只做字段裁剪与结构转换。
 */
@Service
@RequiredArgsConstructor
public class OpenTaskQueryService {

    private final TaskInstanceService taskInstanceService;
    private final TaskInstanceReadSupport taskInstanceReadSupport;

    public OpenTaskDetailVO getTaskDetail(Long instanceId, Long orgId) {
        // 不传 userId：开放面详情不返回接取人暂存
        TaskInstanceDetailResultBO detail = taskInstanceService.getTaskInstanceDetail(
                TaskInstanceDetailParamsBO.builder()
                        .instanceId(instanceId)
                        .orgId(orgId)
                        .build());

        TaskInstanceReadSupport.TaskMetadata meta = taskInstanceReadSupport.loadTaskMetadata(instanceId);
        TaskInstance instance = meta.instance();

        TaskInstanceDetailResultBO.TaskSummaryResultBO task = detail.getTask();
        TaskInstanceDetailResultBO.TaskSubmissionResultBO submission = detail.getSubmission();

        OpenTaskDetailVO vo = new OpenTaskDetailVO();
        vo.setTaskInstanceId(instanceId);
        vo.setBaseTaskId(task.baseTaskId());
        vo.setName(task.name());
        vo.setSubmitFields(task.submitFields() == null ? List.of()
                : task.submitFields().stream().map(this::toSubmitFieldVO).toList());
        vo.setStage(task.stage());
        vo.setSlotIndex(meta.slot().slotIndex());
        vo.setSlotTotal(meta.slot().slotTotal());
        vo.setSerialStep(meta.slot().serialStep());
        vo.setItemId(instance.getItemId());
        vo.setItemTitle(meta.itemTitle());
        vo.setProjectId(instance.getProjectId());
        vo.setProjectTitle(meta.projectTitle());
        vo.setStatus(instance.getStatus());
        vo.setRevision(instance.getRevision());
        vo.setAssignee(toAssigneeVO(task.assignee()));
        vo.setClaimedAt(instance.getClaimedAt());
        vo.setCompletedAt(instance.getCompletedAt());
        vo.setSubmission(new OpenTaskDetailVO.TaskSubmissionVO(
                submission.state(), submission.versionNo(), submission.submittedAt(),
                submission.handoverNote(), toFieldVOs(submission.fields())));
        vo.setSubmissionCount(meta.submissionCount());
        return vo;
    }

    public List<OpenSubmissionVersionVO> listSubmissions(Long instanceId, Long orgId) {
        List<TaskSubmissionVersionResultBO> versions = taskInstanceService.listSubmissionVersions(
                TaskSubmissionVersionsParamsBO.builder()
                        .instanceId(instanceId)
                        .orgId(orgId)
                        .build());
        return versions.stream()
                .map(this::toVersionVO)
                .toList();
    }

    public List<OpenTaskHandoverNoteVO> listHandoverNotes(Long instanceId, Long userId, Long orgId) {
        List<TaskHandoverNoteResultBO> notes = taskInstanceService.listPreviousStageHandoverNotes(
                TaskInstanceOperateParamsBO.builder()
                        .instanceId(instanceId)
                        .userId(userId)
                        .orgId(orgId)
                        .build());
        return notes.stream()
                .map(note -> new OpenTaskHandoverNoteVO(
                        parseUserId(note.taskInstanceId()),
                        note.taskName(),
                        toUserRefVO(note.submitter()),
                        note.submittedAt(),
                        note.handoverNote()))
                .toList();
    }

    public OpenTaskDraftVO getTaskDraft(Long instanceId, Long userId, Long orgId) {
        TaskDraftValuesResultBO draft = taskInstanceService.getTaskDraft(
                TaskInstanceOperateParamsBO.builder()
                        .instanceId(instanceId)
                        .userId(userId)
                        .orgId(orgId)
                        .build());
        return new OpenTaskDraftVO(
                draft.values() == null ? java.util.Map.of() : draft.values(),
                draft.handoverNote());
    }

    private OpenSubmissionVersionVO toVersionVO(TaskSubmissionVersionResultBO version) {
        OpenSubmissionVersionVO vo = new OpenSubmissionVersionVO();
        vo.setVersionNo(version.getVersionNo());
        vo.setStatus(version.getStatus());
        vo.setSubmittedAt(version.getSubmittedAt());
        vo.setSubmitter(toSubmitterVO(version.getSubmitter()));
        vo.setHandoverNote(version.getHandoverNote());
        vo.setReviewedAt(version.getReviewedAt());
        vo.setReviewer(toUserRefVO(version.getReviewer()));
        vo.setReviewComment(version.getReviewComment());
        vo.setUnreadable(version.isUnreadable());
        vo.setValues(toFieldVOs(version.getFields()));
        return vo;
    }

    private OpenSubmitFieldVO toSubmitFieldVO(TaskFormFieldBO field) {
        return new OpenSubmitFieldVO(field.key(), field.label(), field.type(), field.required(), field.options());
    }

    private OpenUserRefVO toUserRefVO(TaskSubmissionVersionResultBO.TaskParticipantResultBO participant) {
        if (participant == null) {
            return null;
        }
        return new OpenUserRefVO(parseUserId(participant.id()), participant.nickname());
    }

    private OpenTaskDetailVO.TaskAssigneeVO toAssigneeVO(
            TaskInstanceDetailResultBO.TaskAssigneeResultBO assignee) {
        if (assignee == null) {
            return null;
        }
        return new OpenTaskDetailVO.TaskAssigneeVO(parseUserId(assignee.id()), assignee.nickname());
    }

    private OpenSubmissionVersionVO.SubmitterVO toSubmitterVO(
            TaskSubmissionVersionResultBO.TaskParticipantResultBO participant) {
        if (participant == null) {
            return null;
        }
        return new OpenSubmissionVersionVO.SubmitterVO(
                parseUserId(participant.id()), participant.nickname());
    }

    /** 站内展示层把用户 ID 序列化为字符串以避免大数精度丢失，开放面统一还原为数值。 */
    private Long parseUserId(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(id);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private List<OpenTaskDetailVO.TaskFieldValueVO> toFieldVOs(
            List<TaskInstanceDetailResultBO.TaskDisplayFieldResultBO> fields) {
        if (fields == null) {
            return List.of();
        }
        return fields.stream().<OpenTaskDetailVO.TaskFieldValueVO>map(field -> switch (field) {
            case TaskInstanceDetailResultBO.TaskTextFieldResultBO text ->
                    new OpenTaskDetailVO.TaskFieldValueVO(
                            text.key(), text.label(), text.type(), text.text(), null);
            case TaskInstanceDetailResultBO.TaskFileFieldResultBO file ->
                    new OpenTaskDetailVO.TaskFieldValueVO(
                            file.key(), file.label(), file.type(), null, toFileVO(file.file()));
        }).toList();
    }

    private OpenTaskDetailVO.TaskFileValueVO toFileVO(TaskAttachmentResultBO attachment) {
        if (attachment == null) {
            return null;
        }
        return new OpenTaskDetailVO.TaskFileValueVO(
                attachment.getId(),
                attachment.getName(),
                attachment.getSizeText(),
                attachment.getSizeBytes(),
                !"unavailable".equals(attachment.getAvailability()));
    }
}
