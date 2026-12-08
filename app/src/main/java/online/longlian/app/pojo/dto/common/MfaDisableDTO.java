package online.longlian.app.pojo.dto.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import online.longlian.app.common.enumeration.MfaVerifyMethod;

@Data
@Schema(description = "关闭两步验证请求参数")
public class MfaDisableDTO {

    @NotBlank(message = "当前密码不能为空")
    @Schema(description = "当前账号密码")
    private String password;

    @NotNull(message = "验证方式不能为空")
    @Schema(description = "验证方式：TOTP 或 RECOVERY_CODE")
    private MfaVerifyMethod method;

    @NotBlank(message = "验证码不能为空")
    @Schema(description = "6 位动态验证码或一次性恢复码")
    private String code;
}
