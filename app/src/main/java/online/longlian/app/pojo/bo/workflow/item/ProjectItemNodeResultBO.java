package online.longlian.app.pojo.bo.workflow.item;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.ItemNodeState;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectItemNodeResultBO {

    private String name;

    private String baseTaskIcon;

    private String baseTaskColor;

    private Integer sort;

    private Integer parallelSort;

    private ItemNodeState state;

    private Integer parallelCount;
}
