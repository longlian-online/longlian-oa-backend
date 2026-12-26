package online.longlian.app.pojo.dto.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@Schema(description = "确认开启 TOTP 两步验证请求参数")
public class MfaTotpConfirmDTO {

    @NotBlank(message = "绑定凭证不能为空")
    @Schema(description = "初始化返回的临时绑定凭证")
    private String setupToken;

    @NotBlank(message = "动态验证码不能为空")
    @Schema(description = "验证器生成的 6 位动态验证码")
    private String code;
}
