package online.longlian.app.pojo.dto.app;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@Schema(description = "添加企划维护者请求")
public class ProjectMaintainerAddDTO {

    @NotNull(message = "请选择要任命的成员")
    @Schema(type = "string", description = "成员用户ID")
    private Long userId;
}
