package online.longlian.app.pojo.bo.workflow.item;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.ItemNodeState;
import online.longlian.common.enumeration.TaskInstanceStatus;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectItemNodeResultBO {

    private Long taskInstanceId;

    private Long baseTaskId;

    private String name;

    private String baseTaskIcon;

    private String baseTaskColor;

    private Integer sort;

    private Integer parallelSort;

    private ItemNodeState state;

    private TaskInstanceStatus taskStatus;

    private Long revision;

    private Integer parallelCount;
}
