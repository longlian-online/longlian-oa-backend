package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "开放接口创建项目请求")
public class OpenProjectItemCreateDTO {

    @NotBlank(message = "标题不能为空")
    @Size(max = 100, message = "标题长度不能超过100")
    @Schema(description = "项目标题", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @NotNull(message = "流程模板不能为空")
    @Schema(type = "string", description = "流程模板ID（通过 GET /open/v1/task-templates 获取），仅用于来源溯源、权限校验与停用原子任务保留额度，不会自动补齐节点", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long taskTemplateId;

    @NotNull(message = "请至少添加一个任务节点")
    @Valid
    @Size(min = 1, message = "请至少添加一个任务节点")
    @Schema(description = "实际要生成的流程节点与可选执行人，服务端完全按此列表生成、不按模板补齐；原样按模板建单时请传入 GET /open/v1/task-templates 返回的 nodes", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<OpenProjectItemNodeCreateDTO> nodes;
}
