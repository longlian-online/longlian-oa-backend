package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口启用中的原子任务")
public class OpenBaseTaskOptionVO {

    @JsonLongIdString
    @Schema(type = "string", description = "原子任务ID")
    private Long id;

    @Schema(description = "原子任务名称")
    private String name;

    @Schema(description = "原子任务说明")
    private String description;

    @Schema(description = "提交字段定义列表")
    private List<OpenSubmitFieldVO> submitFields;
}
