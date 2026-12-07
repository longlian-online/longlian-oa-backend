package online.longlian.app.pojo.dto.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@Schema(description = "更新组织站点导航展示开关请求参数")
public class OrganizationSiteSettingsDTO {

    @NotNull(message = "开关状态不能为空")
    @Schema(description = "是否在广场显示站点导航", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean enabled;
}
