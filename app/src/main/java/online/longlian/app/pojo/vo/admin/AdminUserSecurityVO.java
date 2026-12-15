package online.longlian.app.pojo.vo.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "平台管理端用户安全信息视图对象")
public class AdminUserSecurityVO {

    @JsonLongIdString
    @Schema(type = "string", description = "用户ID")
    private Long id;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "昵称")
    private String nickname;

    @Schema(description = "绑定邮箱")
    private String email;

    @Schema(description = "账号状态：1-启用 0-禁用")
    private Integer status;

    @Schema(description = "是否已开启两步验证")
    private Boolean mfaEnabled;

    @Schema(description = "创建时间")
    private LocalDateTime createdAt;
}
