package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

@Data
@Schema(description = "开放接口绑定企划附件请求")
public class OpenProjectAttachmentCreateDTO {

    @NotNull(message = "文件ID不能为空")
    @Positive(message = "文件ID必须为正整数")
    @Schema(type = "string", description = "已上传完成的企划附件文件ID（bizType=project_attachment）",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private Long fileId;
}
