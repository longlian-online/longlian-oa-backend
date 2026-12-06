package online.longlian.app.pojo.bo.organization.site;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.Status;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationSiteStatusParamsBO {

    private Long siteId;
    private Long orgId;
    private Status status;
}
