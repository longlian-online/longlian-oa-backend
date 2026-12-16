package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.util.List;

/**
 * 开放面企划类型。字段冻结：只增不删。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口企划类型")
public class OpenProjectTypeVO {

    @JsonLongIdString
    @Schema(type = "string", description = "类型ID")
    private Long id;

    @Schema(description = "类型名称")
    private String name;

    @Schema(description = "该类型关联的预置自定义字段及必填规则")
    private List<OpenProjectTypeCustomFieldVO> customFields;

    public OpenProjectTypeVO(Long id, String name) {
        this(id, name, List.of());
    }
}
