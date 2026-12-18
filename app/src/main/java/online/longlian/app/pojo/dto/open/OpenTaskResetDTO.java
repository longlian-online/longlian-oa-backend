package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

@Data
@Schema(description = "开放接口重置任务提交请求（请求体可选）")
public class OpenTaskResetDTO {

    @PositiveOrZero(message = "任务修订号不能为负数")
    @Schema(description = "可选的任务修订号（expectedRevision），传入时做乐观锁匹配")
    private Long expectedRevision;
}
