package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

@Data
@Schema(description = "开放接口代提交任务请求")
public class OpenTaskProxySubmitDTO {

    @NotNull(message = "组员不能为空")
    @Positive(message = "组员ID必须为正整数")
    @Schema(type = "string", description = "归属的当前组织启用组员用户ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long assigneeId;

    @NotNull(message = "提交时间不能为空")
    @Schema(type = "string", example = "2026-10-01 12:00:00",
            description = "记入提交记录的时间（格式 yyyy-MM-dd HH:mm:ss，不能晚于当前时间）",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDateTime submittedAt;

    @NotNull(message = "任务修订号不能为空")
    @PositiveOrZero(message = "任务修订号不能为负数")
    @Schema(description = "当前任务 revision，乐观锁校验", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long expectedRevision;

    @NotNull(message = "提交内容不能为空")
    @Schema(description = "按节点 submitFields 定义填写的提交值（格式同提交任务接口）",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private Map<String, Object> values;

    @Size(max = 500, message = "交接备注不能超过500字")
    @Schema(description = "可选的交接备注，供下一阶段执行人查看，最多 500 字")
    private String handoverNote;
}
