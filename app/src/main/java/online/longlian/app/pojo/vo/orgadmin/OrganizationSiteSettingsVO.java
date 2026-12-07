package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "组织站点导航展示设置")
public class OrganizationSiteSettingsVO {

    @Schema(description = "是否在广场显示站点导航")
    private Boolean enabled;
}
