package online.longlian.app.pojo.bo.organization.presetfield;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationPresetFieldUpdateParamsBO {
    private Long fieldId;
    private Long orgId;
    private String name;
}
