package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口组织预制标签")
public class OpenPresetTagVO {

    @JsonLongIdString
    @Schema(type = "string", description = "预制标签ID")
    private Long id;

    @Schema(description = "预制标签名称")
    private String name;

    @Schema(description = "标签颜色：blue / green / amber / rose / violet")
    private String color;
}
