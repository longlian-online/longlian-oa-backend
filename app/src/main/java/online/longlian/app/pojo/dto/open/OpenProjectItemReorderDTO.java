package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "开放接口保存企划内全部项目顺序请求")
public class OpenProjectItemReorderDTO {

    @NotNull(message = "原项目顺序不能为空")
    @ArraySchema(schema = @Schema(type = "string", description = "原项目ID顺序（乐观锁校验）"))
    private List<@NotNull @Positive Long> expectedItemIds;

    @NotNull(message = "项目顺序不能为空")
    @ArraySchema(schema = @Schema(type = "string", description = "新项目ID顺序"))
    private List<@NotNull @Positive Long> itemIds;
}
