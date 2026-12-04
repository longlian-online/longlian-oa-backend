package online.longlian.app.pojo.bo.workflow.basetask;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.Status;

import java.time.LocalDateTime;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BaseTaskListResultBO {
    private Long id;
    private String name;
    private String description;
    private String icon;
    private String color;
    private List<TaskFormFieldBO> submitFields;
    private Integer refCount;
    private Status status;
    private LocalDateTime createdAt;
}
