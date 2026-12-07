package online.longlian.app.pojo.vo.app;

import online.longlian.app.common.annotation.JsonLongIdString;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "组织简要信息")
public class OrgSimpleInfoVO {

    @JsonLongIdString
    @Schema(type = "string", description = "组织ID")
    private Long id;

    @Schema(description = "组织名称")
    private String name;

    @Schema(description = "组织头像文件url")
    private String avatarUrl;

    @Schema(description = "当前用户在该组织的角色：ORG_OWNER、ORG_USER")
    private String role;

    @Schema(description = "当前用户在该组织的有效管理权限码列表")
    private List<String> permissions;

    @Schema(description = "当前组织是否在广场展示站点导航")
    private Boolean siteNavigationEnabled;
}
