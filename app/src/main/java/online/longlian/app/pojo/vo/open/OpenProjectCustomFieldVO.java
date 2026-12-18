package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口企划自定义字段值")
public class OpenProjectCustomFieldVO {

    @Schema(description = "字段名称")
    private String name;

    @Schema(description = "字段值")
    private String value;
}
