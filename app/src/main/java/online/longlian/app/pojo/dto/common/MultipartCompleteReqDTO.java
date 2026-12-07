package online.longlian.app.pojo.dto.common;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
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
@Schema(description = "完成分块上传请求")
public class MultipartCompleteReqDTO {

    @NotNull(message = "文件ID不能为空")
    @Positive(message = "文件ID不合法")
    @Schema(type = "string", description = "文件ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long fileId;

    @NotBlank(message = "上传会话ID不能为空")
    @Size(max = 256, message = "上传会话ID长度不能超过256")
    @Schema(description = "COS 分块上传会话 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String uploadId;

    @Valid
    @NotEmpty(message = "已完成分块列表不能为空")
    @Schema(description = "已完成分块列表", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<@NotNull(message = "分块项不能为空") CompletedPartDTO> parts;

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    @Schema(description = "单个已完成分块")
    public static class CompletedPartDTO {

        @NotNull(message = "分块编号不能为空")
        @Positive(message = "分块编号必须大于0")
        @Schema(description = "分块编号（从 1 开始）", requiredMode = Schema.RequiredMode.REQUIRED)
        private Integer partNumber;

        @JsonProperty("eTag")
        @JsonAlias("etag")
        @Size(max = 256, message = "分块 ETag 长度不能超过256")
        @Schema(name = "eTag", description = "COS 上传分块响应头返回的 ETag（必填，兼容历史别名 etag）")
        private String eTag;

        /** 请求报文允许使用 eTag 或历史别名 etag 传参，在反序列化后统一校验非空。 */
        @JsonIgnore
        @Schema(hidden = true)
        @AssertTrue(message = "分块 ETag 不能为空")
        public boolean isETagPresent() {
            return eTag != null && !eTag.isBlank();
        }
    }
}
