package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

@Data
@Schema(description = "开放接口分配任务请求")
public class OpenTaskAssignDTO {

    @NotNull(message = "组员不能为空")
    @Positive(message = "组员ID必须为正整数")
    @Schema(type = "string", description = "被分配的当前组织启用组员用户ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long assigneeId;

    @NotNull(message = "任务修订号不能为空")
    @PositiveOrZero(message = "任务修订号不能为负数")
    @Schema(description = "当前任务 revision，乐观锁校验", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long expectedRevision;
}
