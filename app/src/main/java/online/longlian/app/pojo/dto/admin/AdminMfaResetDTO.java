package online.longlian.app.pojo.dto.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "管理员重置两步验证请求参数")
public class AdminMfaResetDTO {

    @NotBlank(message = "请填写重置原因")
    @Size(max = 500, message = "重置原因最多 500 字")
    @Schema(description = "重置原因")
    private String reason;
}
