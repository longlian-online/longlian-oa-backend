package online.longlian.app.pojo.bo.workflow.task;

import java.time.LocalDateTime;

/**
 * 上一阶段任务留下的交接备注。
 */
public record TaskHandoverNoteResultBO(
        String taskInstanceId,
        String taskName,
        TaskSubmissionVersionResultBO.TaskParticipantResultBO submitter,
        LocalDateTime submittedAt,
        String handoverNote
) {
}
