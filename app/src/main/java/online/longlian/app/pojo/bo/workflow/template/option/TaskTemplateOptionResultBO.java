package online.longlian.app.pojo.bo.workflow.template.option;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskTemplateOptionResultBO {

    private Long id;

    private String name;

    private String description;

    private List<TaskTemplateOptionNodeResultBO> nodes;
}
