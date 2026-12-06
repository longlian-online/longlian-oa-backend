package online.longlian.app.pojo.dto.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "创建或更新组织角色请求")
public class OrgRoleSaveDTO {

    @NotBlank(message = "角色名称不能为空")
    @Size(max = 32, message = "角色名称长度不能超过32个字符")
    @Schema(description = "角色名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @Size(max = 200, message = "角色说明长度不能超过200个字符")
    @Schema(description = "角色说明")
    private String description;

    @Schema(description = "绑定的权限编码列表")
    private List<String> permissionCodes;
}
