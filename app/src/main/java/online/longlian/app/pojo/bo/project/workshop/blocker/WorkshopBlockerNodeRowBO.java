package online.longlian.app.pojo.bo.project.workshop.blocker;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.TaskInstanceStatus;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopBlockerNodeRowBO {

    private Long projectId;
    private String projectTitle;
    private String typeName;
    private Long coverFileId;
    private Long thumbnailFileId;
    private Long leaderId;

    private Long itemId;
    private String itemTitle;

    private Long nodeId;
    private String nodeName;
    private Integer sort;
    private Integer parallelSort;

    private Long instanceId;
    private TaskInstanceStatus status;
    private Long assigneeId;
    private LocalDateTime claimedAt;
    private LocalDateTime completedAt;
    private LocalDateTime draftUpdatedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
