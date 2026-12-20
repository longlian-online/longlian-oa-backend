package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "开放接口创建企划请求")
public class OpenProjectCreateDTO {

    @NotBlank(message = "企划名不能为空")
    @Size(max = 100, message = "企划名长度不能超过100")
    @Schema(description = "企划名", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @NotBlank(message = "别名不能为空")
    @Size(max = 100, message = "别名长度不能超过100")
    @Schema(description = "别名", requiredMode = Schema.RequiredMode.REQUIRED)
    private String alias;

    @NotNull(message = "企划类型不能为空")
    @Schema(type = "string", description = "企划类型ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long typeId;

    @Valid
    @Schema(description = "结构化企划标签列表（推荐，不可与旧字段 metadata 同时传入）")
    private List<OpenProjectTagDTO> tags;

    @Valid
    @Schema(description = "结构化企划自定义字段列表（推荐，不可与旧字段 metadata 同时传入；须满足企划类型的必填预置字段）")
    private List<OpenProjectCustomFieldDTO> customFields;

    @Schema(description = "旧版扩展信息(JSON对象字符串)，仅向后兼容保留；不可与 tags/customFields 同时传入", example = "{\"tags\":[]}")
    private String metadata;

    @Schema(description = "企划简介，缺省时为空字符串")
    private String description;

    @NotNull(message = "封面不能为空")
    @Schema(type = "string", description = "封面文件ID（通过 POST /open/v1/files 且 bizType=cover 上传）", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long coverFileId;

    @Schema(type = "string", description = "缩略图文件ID（可选，bizType=thumbnail）")
    private Long thumbnailFileId;
}
