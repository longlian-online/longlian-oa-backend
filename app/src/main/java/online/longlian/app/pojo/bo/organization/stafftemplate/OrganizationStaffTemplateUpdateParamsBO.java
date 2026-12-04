package online.longlian.app.pojo.bo.organization.stafftemplate;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationStaffTemplateUpdateParamsBO {
    private Long templateId;
    private Long orgId;
    private String name;
    private String description;
    private String groupMode;
    private String nameSource;
    private String includeScope;
    private String headerTemplate;
    private String itemTemplate;
    private String footerTemplate;
    private String memberSeparator;
    private String itemSeparator;
    private Boolean isDefault;
    private Integer priority;
}
