package online.longlian.app.pojo.dto.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Schema(description = "批量获取分块上传预签名地址请求")
public class MultipartPartUrlsReqDTO {

    @NotNull(message = "文件ID不能为空")
    @Positive(message = "文件ID不合法")
    @Schema(type = "string", description = "文件ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long fileId;

    @NotBlank(message = "上传会话ID不能为空")
    @Size(max = 256, message = "上传会话ID长度不能超过256")
    @Schema(description = "COS 分块上传会话 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String uploadId;

    @NotEmpty(message = "分块编号列表不能为空")
    @Schema(description = "待签发的分块编号列表（从 1 开始）", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<@NotNull(message = "分块编号不能为空") @Positive(message = "分块编号必须大于0") Integer> partNumbers;
}
