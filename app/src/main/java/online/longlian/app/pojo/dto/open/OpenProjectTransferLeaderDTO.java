package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

@Data
@Schema(description = "开放接口转移企划负责人请求")
public class OpenProjectTransferLeaderDTO {

    @NotNull(message = "新负责人不能为空")
    @Positive(message = "新负责人ID必须为正整数")
    @Schema(type = "string", description = "新企划负责人用户ID（须为当前组织启用组员）", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long leaderId;
}
