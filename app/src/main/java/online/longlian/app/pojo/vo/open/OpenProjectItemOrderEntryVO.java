package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口项目排序条目")
public class OpenProjectItemOrderEntryVO {

    @JsonLongIdString
    @Schema(type = "string", description = "项目ID")
    private Long id;

    @Schema(description = "项目标题")
    private String title;
}
