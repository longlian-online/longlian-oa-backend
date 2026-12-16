package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口企划标签项")
public class OpenProjectTagDTO {

    @NotBlank(message = "标签键不能为空")
    @Schema(description = "标签名（非空白字符串）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String key;

    @Schema(description = "标签值（可选字符串）")
    private String value;

    @Pattern(regexp = "^(|blue|green|amber|rose|violet)$", message = "标签颜色仅支持 blue、green、amber、rose、violet")
    @Schema(description = "标签颜色：blue / green / amber / rose / violet（可选）")
    private String color;
}
