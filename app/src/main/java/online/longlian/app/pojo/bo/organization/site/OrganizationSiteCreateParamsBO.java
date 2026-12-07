package online.longlian.app.pojo.bo.organization.site;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationSiteCreateParamsBO {

    private Long orgId;
    private Long creatorId;
    private Long groupId;
    private String name;
    private String url;
    private String icon;
    private Long iconFileId;
    private String description;
    private Integer priority;
}
