package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import online.longlian.common.enumeration.ProjectStatus;

import java.util.List;

@Data
@Schema(description = "开放接口全量编辑企划请求")
public class OpenProjectUpdateDTO {

    @NotBlank(message = "企划名不能为空")
    @Size(max = 100, message = "企划名长度不能超过100")
    @Schema(description = "企划名", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @NotBlank(message = "别名不能为空")
    @Size(max = 100, message = "别名长度不能超过100")
    @Schema(description = "别名", requiredMode = Schema.RequiredMode.REQUIRED)
    private String alias;

    @NotNull(message = "企划简介不能为空")
    @Schema(description = "企划简介（允许传空字符串清空）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String description;

    @NotNull(message = "企划标签不能为空")
    @Valid
    @Schema(description = "结构化企划标签数组（无标签传 []）", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<OpenProjectTagDTO> tags;

    @Valid
    @Schema(description = "结构化企划自定义字段数组（缺省按 [] 全量覆盖，须满足目标企划类型的必填预置字段）")
    private List<OpenProjectCustomFieldDTO> customFields;

    @Positive(message = "企划类型ID必须为正整数")
    @Schema(type = "string", description = "企划类型ID；省略时保留原类型")
    private Long typeId;

    @Schema(description = "目标状态：IN_PROGRESS-进行中，COMPLETED-已完成（禁止修改为 ARCHIVED，省略时保留原状态）")
    private ProjectStatus status;

    @Positive(message = "封面文件ID必须为正整数")
    @Schema(type = "string", description = "新封面文件ID（bizType=cover）；省略时保留原封面")
    private Long coverFileId;

    @Positive(message = "缩略图文件ID必须为正整数")
    @Schema(type = "string", description = "新缩略图文件ID（bizType=thumbnail）；省略时保留原缩略图")
    private Long thumbnailFileId;
}
