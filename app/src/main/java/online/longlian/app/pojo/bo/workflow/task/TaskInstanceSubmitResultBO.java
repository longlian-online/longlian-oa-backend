package online.longlian.app.pojo.bo.workflow.task;

import lombok.AllArgsConstructor;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Data
@AllArgsConstructor
public class TaskInstanceSubmitResultBO {
    private Long submissionId;
    private LocalDateTime triggeredAt;
    private List<ItemStageNodeStatusBO> beforeNodes;
    private List<Map<String, Object>> formFields;

    public TaskInstanceSubmitResultBO(Long submissionId, LocalDateTime triggeredAt,
                                      List<ItemStageNodeStatusBO> beforeNodes) {
        this(submissionId, triggeredAt, beforeNodes, List.of());
    }
}
