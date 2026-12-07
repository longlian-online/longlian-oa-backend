package online.longlian.app.pojo.bo.organization.site;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationSiteGroupCreateParamsBO {

    private Long orgId;
    private Long creatorId;
    private String name;
    private Integer priority;
}
