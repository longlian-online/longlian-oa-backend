package online.longlian.app.pojo.dto.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "更新组织权限定义请求")
public class OrgPermissionUpdateDTO {

    @NotBlank(message = "权限名称不能为空")
    @Size(max = 50, message = "权限名称长度不能超过50个字符")
    @Schema(description = "权限名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @NotBlank(message = "权限分组不能为空")
    @Size(max = 32, message = "权限分组长度不能超过32个字符")
    @Schema(description = "分组名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String groupName;

    @Size(max = 200, message = "权限说明长度不能超过200个字符")
    @Schema(description = "权限说明")
    private String description;

    @Schema(description = "展示排序，值越小越靠前")
    private Integer sortOrder;
}
