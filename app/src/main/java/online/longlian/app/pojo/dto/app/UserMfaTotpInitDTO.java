package online.longlian.app.pojo.dto.app;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@Schema(description = "用户端初始化 TOTP 绑定请求参数")
public class UserMfaTotpInitDTO {

    @NotBlank(message = "身份核验方式不能为空")
    @Schema(description = "身份核验方式：PASSWORD 或 EMAIL_CODE")
    private String verifyType;

    @Schema(description = "当前账号密码（verifyType=PASSWORD 时必填）")
    private String password;

    @Schema(description = "邮箱验证码（verifyType=EMAIL_CODE 时必填）")
    private String emailCode;
}
