package online.longlian.app.pojo.bo.organization.presettag;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationPresetTagListResultBO {
    private Long id;
    private String name;
    private String color;
    private Integer priority;
}
