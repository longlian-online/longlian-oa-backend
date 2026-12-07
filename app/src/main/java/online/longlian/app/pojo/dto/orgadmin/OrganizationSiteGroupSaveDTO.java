package online.longlian.app.pojo.dto.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "创建或更新组织站点分组请求参数")
public class OrganizationSiteGroupSaveDTO {

    @NotBlank(message = "分组名称不能为空")
    @Size(max = 32, message = "分组名称不能超过 32 个字符")
    @Schema(description = "分组名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @Schema(description = "分组排序权重，值越大越靠前；创建时默认 0，更新省略时保持原值")
    private Integer priority;
}
