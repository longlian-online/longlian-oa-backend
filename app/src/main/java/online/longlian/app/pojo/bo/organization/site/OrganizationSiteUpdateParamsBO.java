package online.longlian.app.pojo.bo.organization.site;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationSiteUpdateParamsBO {

    private Long siteId;
    private Long orgId;
    private Long operatorId;
    private String name;
    private String url;
    private String groupName;
    private String icon;
    private Long iconFileId;
    private String description;
    private Boolean resident;
    private Integer priority;
}
