package online.longlian.app.pojo.dto.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@Schema(description = "重新生成一次性恢复码请求参数")
public class MfaRegenerateRecoveryCodesDTO {

    @NotBlank(message = "动态验证码不能为空")
    @Schema(description = "当前验证器生成的 6 位动态验证码")
    private String code;
}
