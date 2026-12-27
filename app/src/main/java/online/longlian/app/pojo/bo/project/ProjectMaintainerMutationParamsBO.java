package online.longlian.app.pojo.bo.project;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectMaintainerMutationParamsBO {
    private Long projectId;
    private Long orgId;
    private Long operatorId;
    private Long targetUserId;
    @Builder.Default
    private boolean allowAdminOverride = true;
}
