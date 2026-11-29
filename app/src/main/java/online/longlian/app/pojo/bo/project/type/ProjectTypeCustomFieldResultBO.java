package online.longlian.app.pojo.bo.project.type;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectTypeCustomFieldResultBO {
    private Long presetFieldId;
    private String name;
    private Boolean required;
}
