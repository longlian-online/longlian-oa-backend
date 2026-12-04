package online.longlian.app.pojo.bo.project.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.Status;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectChangeStatusParamsBO {
    private Long projectId;
    private Long orgId;
    private Status status;
}
