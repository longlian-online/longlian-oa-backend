package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口企划类型自定义字段配置")
public class OpenProjectTypeCustomFieldVO {

    @JsonLongIdString
    @Schema(type = "string", description = "组织预置字段ID")
    private Long presetFieldId;

    @Schema(description = "字段名称")
    private String name;

    @Schema(description = "是否必填")
    private Boolean required;
}
