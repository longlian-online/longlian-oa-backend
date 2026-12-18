package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "开放接口修改项目标题请求")
public class OpenProjectItemUpdateDTO {

    @NotBlank(message = "项目标题不能为空")
    @Size(max = 100, message = "项目标题长度不能超过100")
    @Schema(description = "项目标题", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;
}
