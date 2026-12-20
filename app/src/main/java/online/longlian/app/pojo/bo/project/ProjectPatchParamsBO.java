package online.longlian.app.pojo.bo.project;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.ProjectStatus;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectPatchParamsBO {
    private Long projectId;
    private Long orgId;
    private Long userId;
    @Builder.Default
    private boolean allowAdminOverride = true;
    private String title;
    private String alias;
    private String description;
    private List<ProjectTagBO> tags;
    private List<ProjectCustomFieldBO> customFields;
    private Long typeId;
    private Long coverFileId;
    private Long thumbnailFileId;
    private ProjectStatus status;
}
