package online.longlian.app.pojo.vo.admin;

import online.longlian.app.common.annotation.JsonLongIdString;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "管理员登录结果视图对象")
public class AdminLoginVO {

    @JsonLongIdString
    @Schema(description = "管理员ID", type = "string")
    private Long adminId;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "角色")
    private String role;

    @Schema(description = "登录令牌")
    private String token;

    @Schema(description = "是否需要完成两步验证")
    private Boolean mfaRequired;

    @Schema(description = "两步验证临时挑战凭证")
    private String mfaChallengeToken;

    @Schema(description = "当前管理员可用的两步验证方式")
    private List<String> mfaMethods;

    @Schema(description = "使用恢复码登录后的剩余可用恢复码数量")
    private Integer remainingRecoveryCodes;
}
