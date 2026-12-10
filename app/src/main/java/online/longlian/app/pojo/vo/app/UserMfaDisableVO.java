package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "用户关闭两步验证后返回的新会话凭证")
public class UserMfaDisableVO {

    @Schema(description = "新的访问凭证")
    private String token;

    @Schema(description = "新的刷新凭证")
    private String refreshToken;
}
