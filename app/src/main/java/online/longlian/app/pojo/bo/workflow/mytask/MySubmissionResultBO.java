package online.longlian.app.pojo.bo.workflow.mytask;

import lombok.Builder;
import lombok.Getter;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionResultBO;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Builder
public class MySubmissionResultBO {

    private final Long instanceId;
    private final Long itemId;
    private final Long projectId;
    private final String projectName;
    private final String itemTitle;
    private final String nodeName;
    private final LocalDateTime latestSubmittedAt;
    private final int submissionCount;
    private final List<SubmissionEntryResultBO> submissions;

    @Getter
    @Builder
    public static class SubmissionEntryResultBO {
        private final Long submissionId;
        private final Integer versionNo;
        private final LocalDateTime submittedAt;
        private final LocalDateTime reviewedAt;
        private final TaskSubmissionVersionResultBO.TaskParticipantResultBO reviewer;
        private final String reviewComment;
        private final List<TaskInstanceDetailResultBO.TaskDisplayFieldResultBO> fields;
        private final boolean unreadable;
    }
}
