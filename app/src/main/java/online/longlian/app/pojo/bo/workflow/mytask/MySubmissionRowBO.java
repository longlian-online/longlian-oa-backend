package online.longlian.app.pojo.bo.workflow.mytask;

import lombok.Data;
import online.longlian.common.enumeration.TaskSubmissionStatus;

import java.time.LocalDateTime;

@Data
public class MySubmissionRowBO {

    private Long submissionId;
    private Long instanceId;
    private Long itemId;
    private Long projectId;
    private Long nodeId;
    private String projectName;
    private String itemTitle;
    private String nodeName;
    private Integer stageSort;
    private String metaSchema;
    private Integer versionNo;
    private TaskSubmissionStatus status;
    private String metadata;
    private LocalDateTime submittedAt;
    private Long reviewerId;
    private LocalDateTime reviewedAt;
    private String reviewComment;
}
