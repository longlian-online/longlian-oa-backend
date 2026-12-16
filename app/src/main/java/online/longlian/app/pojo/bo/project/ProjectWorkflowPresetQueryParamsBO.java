package online.longlian.app.pojo.bo.project;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectWorkflowPresetQueryParamsBO {

    private Long projectId;
    private Long orgId;
    private Long viewerUserId;
    private boolean allowAdminOverride;
    @Builder.Default
    private boolean allowPersonalTemplate = true;
}
