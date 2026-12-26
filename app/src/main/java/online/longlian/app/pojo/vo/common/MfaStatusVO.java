package online.longlian.app.pojo.vo.common;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "两步验证状态视图对象")
public class MfaStatusVO {

    @Schema(description = "是否已开启两步验证")
    private Boolean enabled;

    @Schema(description = "开启时间")
    private LocalDateTime enabledAt;

    @Schema(description = "已启用的认证因子列表")
    private List<String> methods;

    @Schema(description = "剩余可用的一次性恢复码数量")
    private Integer remainingRecoveryCodes;
}
