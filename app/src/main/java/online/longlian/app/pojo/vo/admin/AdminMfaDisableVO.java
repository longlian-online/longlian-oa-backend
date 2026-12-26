package online.longlian.app.pojo.vo.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "管理员关闭两步验证后返回的新登录凭证")
public class AdminMfaDisableVO {

    @Schema(description = "新的管理员访问凭证")
    private String token;
}
