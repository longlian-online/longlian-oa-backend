package online.longlian.app.pojo.bo.workflow.basetask;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BaseTaskCreateParamsBO {
    private Long orgId;
    private Long creatorId;
    private String name;
    private String description;
    private String icon;
    private String color;
    private List<TaskFormFieldBO> submitFields;
}
