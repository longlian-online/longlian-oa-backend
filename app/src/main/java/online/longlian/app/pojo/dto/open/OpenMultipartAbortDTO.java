package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "开放接口中止分块上传请求")
public class OpenMultipartAbortDTO {

    @NotNull(message = "文件ID不能为空")
    @Positive(message = "文件ID必须为正整数")
    @Schema(type = "string", description = "初始化分块上传返回的 fileId", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long fileId;

    @NotBlank(message = "上传会话ID不能为空")
    @Size(max = 256, message = "上传会话ID长度不能超过256")
    @Schema(description = "分块上传会话 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String uploadId;
}
