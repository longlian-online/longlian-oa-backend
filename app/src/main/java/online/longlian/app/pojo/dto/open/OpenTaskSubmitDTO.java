package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Map;

@Data
@Schema(description = "开放接口提交任务请求")
public class OpenTaskSubmitDTO {

    @NotNull(message = "提交内容不能为空")
    @Schema(description = "按节点 submitFields（来自 GET /open/v1/items/{itemId}/flow）的 key 填写提交值，禁止传未定义的 key。"
            + "各字段类型传值格式："
            + "text/textarea 传字符串；"
            + "number 传十进制数字字符串（如 \"12.5\"，不可传 JSON 数字；有效数字≤24位、整数≤18位、小数≤12位）；"
            + "select 传字符串且必须命中字段 options；"
            + "file 传单键对象 {\"fileId\":\"<正整数字符串>\"}（fileId 来自 POST /open/v1/files，bizType=task_submit 并完成直传）。"
            + "required=true 的字段不可缺失或为空白；选填字段可省略、传 null 或空串",
            example = "{\"title\":\"第1话初稿\",\"wordCount\":\"3500\",\"level\":\"A\",\"attachment\":{\"fileId\":\"1860000000000000001\"}}",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private Map<String, Object> values;

    @Size(max = 500, message = "交接备注不能超过500字")
    @Schema(description = "可选的交接备注，供下一阶段执行人查看，最多 500 字")
    private String handoverNote;
}
