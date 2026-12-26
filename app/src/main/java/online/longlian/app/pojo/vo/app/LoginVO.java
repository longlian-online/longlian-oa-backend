package online.longlian.app.pojo.vo.app;

import online.longlian.app.common.annotation.JsonLongIdString;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Builder
@NoArgsConstructor
@AllArgsConstructor
@Data
@Schema(description = "登录返回信息")
public class LoginVO {

    @JsonLongIdString
    @Schema(type = "string", description = "用户id")
    private Long userId;

    @JsonLongIdString
    @Schema(type = "string", description = "默认组织ID，不参与后续鉴权")
    private Long defaultOrgId;

    @Schema(description = "用户认证token")
    private String token;

    @Schema(description = "刷新凭证。只用于换发访问凭证，不能当作访问凭证")
    private String refreshToken;

    @Schema(description = "默认组织内的角色，仅供展示。没有可用默认组织时为空")
    private String role;

    @Schema(description = "是否需要完成两步验证")
    private Boolean mfaRequired;

    @Schema(description = "两步验证临时挑战凭证")
    private String mfaChallengeToken;

    @Schema(description = "当前账号可用的两步验证方式")
    private List<String> mfaMethods;

    @Schema(description = "使用恢复码登录后的剩余可用恢复码数量")
    private Integer remainingRecoveryCodes;
}
