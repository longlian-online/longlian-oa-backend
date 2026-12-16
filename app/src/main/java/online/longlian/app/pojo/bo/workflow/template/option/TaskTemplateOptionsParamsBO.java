package online.longlian.app.pojo.bo.workflow.template.option;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskTemplateOptionsParamsBO {
    private Long orgId;
    private Long userId;
    @Builder.Default
    private boolean includePersonal = true;
}
