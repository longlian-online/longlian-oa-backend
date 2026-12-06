package online.longlian.app.pojo.bo.workflow.mytask;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class MySubmissionRowBO {

    private Long instanceId;
    private Long itemId;
    private Long projectId;
    private String projectName;
    private String itemTitle;
    private String nodeName;
    private String metaSchema;
    private LocalDateTime latestSubmittedAt;
    private Integer submissionCount;
    private Integer latestVersionNo;
}
