package online.longlian.app.pojo.dto.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "分配成员组织角色请求（覆盖式）")
public class OrgMemberAssignRolesDTO {

    @NotNull(message = "角色列表不能为空")
    @Schema(description = "角色ID列表（空数组表示清空全部自定义管理角色）", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<Long> roleIds;
}
