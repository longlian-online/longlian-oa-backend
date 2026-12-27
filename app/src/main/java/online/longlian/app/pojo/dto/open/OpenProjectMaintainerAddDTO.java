package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@Schema(description = "开放接口添加企划维护者请求")
public class OpenProjectMaintainerAddDTO {

    @NotNull(message = "userId 不能为空")
    @Schema(type = "string", description = "目标成员用户ID")
    private Long userId;
}
