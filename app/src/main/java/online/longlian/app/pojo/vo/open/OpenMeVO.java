package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

/**
 * 开放面当前密钥身份自省响应。字段冻结：只增不删。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口当前密钥身份信息")
public class OpenMeVO {

    @JsonLongIdString
    @Schema(type = "string", description = "当前密钥所属用户ID")
    private Long userId;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "昵称")
    private String nickname;

    @JsonLongIdString
    @Schema(type = "string", description = "当前密钥绑定的组织ID")
    private Long orgId;

    @Schema(description = "组织名称")
    private String orgName;

    @JsonLongIdString
    @Schema(type = "string", description = "当前密钥ID")
    private Long keyId;

    @Schema(description = "当前密钥名称")
    private String keyName;

    @Schema(description = "当前密钥用户在当前组织是否具备企划代管权限（org:planning-override，含组织所有者）")
    private boolean hasPlanningOverride;
}
