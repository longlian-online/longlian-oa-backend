package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

/**
 * 开放面资源创建通用响应（返回新创建资源的字符串 ID）。字段冻结：只增不删。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口创建资源响应")
public class OpenResourceCreatedVO {

    @JsonLongIdString
    @Schema(type = "string", description = "新建资源ID")
    private Long id;
}
