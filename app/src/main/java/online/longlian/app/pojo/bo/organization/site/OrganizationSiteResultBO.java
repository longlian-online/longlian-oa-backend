package online.longlian.app.pojo.bo.organization.site;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.Status;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationSiteResultBO {

    private Long id;
    private String name;
    private String url;
    private String groupName;
    private String icon;
    private Long iconFileId;
    private String iconUrl;
    private String description;
    private Boolean resident;
    private Integer priority;
    private Status status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
