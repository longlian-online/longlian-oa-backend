package online.longlian.app.pojo.dto.app;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.util.Map;

@Data
@Schema(description = "提交任务请求参数")
public class TaskSubmitDTO {

    @NotNull
    @Schema(description = "按服务器提交字段定义填写的值；文件仅传 fileId", requiredMode = Schema.RequiredMode.REQUIRED)
    private Map<String, Object> values;

    @Size(max = 500, message = "交接备注不能超过500字")
    @Schema(description = "可选的交接备注，供下一阶段成员打开提交页时置顶查看，最多 500 字")
    private String handoverNote;
}
