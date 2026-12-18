package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口组织预置表单字段")
public class OpenPresetFieldVO {

    @JsonLongIdString
    @Schema(type = "string", description = "预置字段ID")
    private Long id;

    @Schema(description = "预置字段名称")
    private String name;
}
