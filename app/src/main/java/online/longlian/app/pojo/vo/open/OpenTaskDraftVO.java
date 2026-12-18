package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口任务暂存内容")
public class OpenTaskDraftVO {

    @Schema(description = "按表单键名保存的暂存值对象，未暂存时为空对象")
    private Map<String, Object> values;

    @Schema(description = "暂存的交接备注，未填写为空")
    private String handoverNote;
}
