package online.longlian.app.pojo.bo.organization.site;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationSiteGroupResultBO {

    private Long id;
    private String name;
    private Integer priority;
    private Long siteCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
