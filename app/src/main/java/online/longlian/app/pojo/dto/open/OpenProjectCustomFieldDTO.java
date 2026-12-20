package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口企划自定义字段项")
public class OpenProjectCustomFieldDTO {

    @NotBlank(message = "自定义字段名不能为空")
    @Schema(description = "字段名称（对应企划类型配置的预置字段名）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @NotNull(message = "自定义字段值不能为 null")
    @Schema(description = "字段文本值（允许空字符串，但必填字段须为非空白文本）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String value;
}
