package online.longlian.app.pojo.vo.common;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "TOTP 绑定初始化结果视图对象")
public class MfaTotpInitVO {

    @Schema(description = "临时绑定凭证")
    private String setupToken;

    @Schema(description = "标准 otpauth:// 二维码内容")
    private String otpauthUri;

    @Schema(description = "可手动输入的 Base32 密钥")
    private String manualSecret;
}
