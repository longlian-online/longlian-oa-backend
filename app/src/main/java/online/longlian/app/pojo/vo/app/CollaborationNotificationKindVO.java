package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
@Schema(description = "可配置的协作通知类型")
public class CollaborationNotificationKindVO {

    @Schema(description = "协作通知类型标识")
    private String kind;

    @Schema(description = "展示名称")
    private String label;

    @Schema(description = "设置项说明")
    private String hint;
}
