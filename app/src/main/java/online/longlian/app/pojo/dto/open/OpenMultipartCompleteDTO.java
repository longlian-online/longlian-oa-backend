package online.longlian.app.pojo.dto.open;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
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
@Schema(description = "开放接口完成分块上传请求")
public class OpenMultipartCompleteDTO {

    @NotNull(message = "文件ID不能为空")
    @Positive(message = "文件ID必须为正整数")
    @Schema(type = "string", description = "初始化分块上传返回的 fileId", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long fileId;

    @NotBlank(message = "上传会话ID不能为空")
    @Size(max = 256, message = "上传会话ID长度不能超过256")
    @Schema(description = "分块上传会话 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String uploadId;

    @Valid
    @NotEmpty(message = "已完成分块列表不能为空")
    @Schema(description = "已完成分块列表（须覆盖 1..partCount 全部分块）", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<@NotNull(message = "分块项不能为空") CompletedPartDTO> parts;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "单个已完成分块")
    public static class CompletedPartDTO {

        @NotNull(message = "分块编号不能为空")
        @Positive(message = "分块编号必须大于0")
        @Schema(description = "分块编号（从 1 开始）", requiredMode = Schema.RequiredMode.REQUIRED)
        private Integer partNumber;

        @JsonProperty("eTag")
        @NotBlank(message = "分块 ETag 不能为空")
        @Size(max = 256, message = "分块 ETag 长度不能超过256")
        @Schema(name = "eTag", description = "存储服务分块 PUT 响应头返回的 ETag",
                requiredMode = Schema.RequiredMode.REQUIRED)
        private String eTag;
    }
}
