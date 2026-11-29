package online.longlian.app.pojo.bo.workflow.mytask;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class ClaimedTaskLoadParamsBO {
    private Long orgId;
    private List<Long> assigneeIds;
}
