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
    private Long groupId;
    private String groupName;
    private Integer groupPriority;
    private String name;
    private String url;
    private String icon;
    private Long iconFileId;
    private String iconUrl;
    private String description;
    private Integer priority;
    private Status status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
