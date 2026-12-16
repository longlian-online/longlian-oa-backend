package online.longlian.app.pojo.bo.project;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectAttachmentCreateParamsBO {
    private Long projectId;
    private Long fileId;
    private Long userId;
    private Long orgId;
    @Builder.Default
    private boolean allowAdminOverride = true;
}
