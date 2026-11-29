package online.longlian.app.service.open;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.app.taskinstance.TaskAttachmentResultBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceDetailParamsBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskInstanceDetailResultBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskSubmissionVersionResultBO;
import online.longlian.app.pojo.bo.app.taskinstance.TaskSubmissionVersionsParamsBO;
import online.longlian.app.pojo.bo.open.OpenSubmissionFieldBO;
import online.longlian.app.pojo.bo.open.OpenSubmissionFileBO;
import online.longlian.app.pojo.bo.open.OpenSubmissionVersionBO;
import online.longlian.app.pojo.bo.open.OpenTaskDetailBO;
import online.longlian.app.pojo.bo.open.OpenTaskDetailParamsBO;
import online.longlian.app.pojo.bo.open.OpenTaskParticipantBO;
import online.longlian.app.pojo.bo.open.OpenTaskSubmissionBO;
import online.longlian.app.pojo.bo.open.OpenTaskSubmissionsParamsBO;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.service.app.taskinstance.TaskInstanceReadSupport;
import online.longlian.app.service.app.taskinstance.TaskInstanceService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 开放面任务实例查询：复用任务域服务与只读支撑，只做字段裁剪与结构转换。
 */
@Service
@RequiredArgsConstructor
public class OpenTaskQueryServiceImpl implements OpenTaskQueryService {

    private final TaskInstanceService taskInstanceService;
    private final TaskInstanceReadSupport taskInstanceReadSupport;

    @Override
    public OpenTaskDetailBO getTaskDetail(OpenTaskDetailParamsBO params) {
        // 不传 userId：开放面详情不返回接取人暂存
        TaskInstanceDetailResultBO detail = taskInstanceService.getTaskInstanceDetail(
                TaskInstanceDetailParamsBO.builder()
                        .instanceId(params.instanceId())
                        .orgId(params.orgId())
                        .build());

        TaskInstanceReadSupport.TaskMetadata meta = taskInstanceReadSupport.loadTaskMetadata(params.instanceId());
        TaskInstance instance = meta.instance();

        TaskInstanceDetailResultBO.TaskSummaryResultBO task = detail.getTask();
        TaskInstanceDetailResultBO.TaskSubmissionResultBO submission = detail.getSubmission();
        return new OpenTaskDetailBO(
                params.instanceId(),
                task.name(),
                task.stage(),
                meta.slot().slotIndex(),
                meta.slot().slotTotal(),
                meta.slot().serialStep(),
                instance.getItemId(),
                meta.itemTitle(),
                instance.getProjectId(),
                meta.projectTitle(),
                instance.getStatus(),
                instance.getRevision(),
                toParticipant(task.assignee()),
                new OpenTaskSubmissionBO(
                        submission.state(), submission.submittedAt(), toFields(submission.fields())),
                meta.submissionCount());
    }

    @Override
    public List<OpenSubmissionVersionBO> listSubmissions(OpenTaskSubmissionsParamsBO params) {
        List<TaskSubmissionVersionResultBO> versions = taskInstanceService.listSubmissionVersions(
                TaskSubmissionVersionsParamsBO.builder()
                        .instanceId(params.instanceId())
                        .orgId(params.orgId())
                        .build());
        return versions.stream()
                .map(version -> new OpenSubmissionVersionBO(
                        version.getVersionNo(),
                        version.getSubmittedAt(),
                        toParticipant(version.getSubmitter()),
                        toFields(version.getFields())))
                .toList();
    }

    private OpenTaskParticipantBO toParticipant(TaskInstanceDetailResultBO.TaskAssigneeResultBO assignee) {
        if (assignee == null) {
            return null;
        }
        return new OpenTaskParticipantBO(parseUserId(assignee.id()), assignee.nickname());
    }

    private OpenTaskParticipantBO toParticipant(TaskSubmissionVersionResultBO.TaskParticipantResultBO participant) {
        if (participant == null) {
            return null;
        }
        return new OpenTaskParticipantBO(parseUserId(participant.id()), participant.nickname());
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

    private List<OpenSubmissionFieldBO> toFields(List<TaskInstanceDetailResultBO.TaskDisplayFieldResultBO> fields) {
        if (fields == null) {
            return List.of();
        }
        return fields.stream().<OpenSubmissionFieldBO>map(field -> switch (field) {
            case TaskInstanceDetailResultBO.TaskTextFieldResultBO text -> new OpenSubmissionFieldBO(
                    text.key(), text.label(), text.type(), text.text(), null);
            case TaskInstanceDetailResultBO.TaskFileFieldResultBO file -> new OpenSubmissionFieldBO(
                    file.key(), file.label(), file.type(), null, toFile(file.file()));
        }).toList();
    }

    private OpenSubmissionFileBO toFile(TaskAttachmentResultBO attachment) {
        if (attachment == null) {
            return null;
        }
        return new OpenSubmissionFileBO(attachment.getId(), attachment.getName(), attachment.getSizeText());
    }
}
