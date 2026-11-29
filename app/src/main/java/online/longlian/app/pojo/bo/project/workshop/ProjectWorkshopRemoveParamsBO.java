package online.longlian.app.pojo.bo.project.workshop;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectWorkshopRemoveParamsBO {
    private Long projectId;
    private Long userId;
    private Long orgId;
}
