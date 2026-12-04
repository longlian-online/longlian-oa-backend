package online.longlian.app.pojo.bo.organization.stafftemplate;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationStaffTemplateResultBO {
    private Long id;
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
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
