package online.longlian.app.pojo.bo.workflow.mytask;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ProjectClaimedTaskParamsBO {
    private Long projectId;
    private Long assigneeId;
}
