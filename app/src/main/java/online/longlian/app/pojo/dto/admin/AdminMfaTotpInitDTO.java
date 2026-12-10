package online.longlian.app.pojo.dto.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@Schema(description = "管理端初始化 TOTP 绑定请求参数")
public class AdminMfaTotpInitDTO {

    @NotBlank(message = "当前密码不能为空")
    @Schema(description = "当前管理员密码")
    private String password;
}
