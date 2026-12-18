package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口企划标签")
public class OpenProjectTagVO {

    @Schema(description = "标签名")
    private String key;

    @Schema(description = "标签值，未填写时为空")
    private String value;

    @Schema(description = "标签颜色：blue / green / amber / rose / violet")
    private String color;
}
