package online.longlian.app.pojo.vo.common;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "一次性恢复码视图对象（仅在生成时展示一次）")
public class MfaRecoveryCodesVO {

    @Schema(description = "一次性恢复码列表")
    private List<String> recoveryCodes;
}
