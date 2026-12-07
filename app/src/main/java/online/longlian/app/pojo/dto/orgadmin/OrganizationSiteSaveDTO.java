package online.longlian.app.pojo.dto.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "创建或更新组织站点导航请求参数")
public class OrganizationSiteSaveDTO {

    @NotBlank(message = "站点名称不能为空")
    @Size(max = 50, message = "站点名称不能超过 50 个字符")
    @Schema(description = "站点名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @NotBlank(message = "跳转地址不能为空")
    @Size(max = 500, message = "跳转地址不能超过 500 个字符")
    @Schema(description = "跳转地址（仅支持 http:// 或 https://）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String url;

    @Size(max = 32, message = "分组名称不能超过 32 个字符")
    @Schema(description = "分组名称，留空表示未分组")
    private String groupName;

    @Size(max = 64, message = "Lucide 图标组件名不能超过 64 个字符")
    @Schema(description = "Lucide 图标组件名（PascalCase，如 Languages、Globe），与 iconFileId 互斥")
    private String icon;

    @Positive(message = "站点图标文件ID不合法")
    @Schema(type = "string", description = "自定义站点图标文件ID（由 /common/file/upload bizType=site_icon 上传），与 icon 互斥")
    private Long iconFileId;

    @Size(max = 200, message = "站点说明不能超过 200 个字符")
    @Schema(description = "站点说明")
    private String description;

    @Schema(description = "是否设为常驻；创建时默认 false，更新省略时保持原值")
    private Boolean resident;

    @Schema(description = "排序权重，值越大越靠前；创建时默认 0，更新省略时保持原值")
    private Integer priority;
}
