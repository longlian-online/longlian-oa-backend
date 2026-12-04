package online.longlian.app.pojo.bo.organization.presetfield;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationPresetFieldCreateParamsBO {
    private Long orgId;
    private Long creatorId;
    private String name;
}
