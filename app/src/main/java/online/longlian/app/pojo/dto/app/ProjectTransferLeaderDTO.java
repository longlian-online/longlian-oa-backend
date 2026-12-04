package online.longlian.app.pojo.dto.app;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@Schema(description = "转移企划负责人请求参数")
public class ProjectTransferLeaderDTO {

    @NotNull(message = "请选择新负责人")
    @Schema(type = "string", description = "新负责人用户ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long leaderId;
}
