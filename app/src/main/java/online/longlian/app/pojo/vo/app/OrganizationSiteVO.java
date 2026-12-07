package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "广场站点导航条目")
public class OrganizationSiteVO {

    @JsonLongIdString
    @Schema(type = "string", description = "站点ID")
    private Long id;

    @Schema(description = "站点名称")
    private String name;

    @Schema(description = "跳转地址")
    private String url;

    @Schema(description = "分组名称")
    private String groupName;

    @Schema(description = "Lucide 图标组件名")
    private String icon;

    @JsonLongIdString
    @Schema(type = "string", description = "自定义站点图标文件ID")
    private Long iconFileId;

    @Schema(description = "自定义站点图标访问地址")
    private String iconUrl;

    @Schema(description = "站点说明")
    private String description;

    @Schema(description = "是否常驻")
    private Boolean resident;

    @Schema(description = "排序权重")
    private Integer priority;
}
