package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import online.longlian.common.enumeration.ProjectStatus;

import java.util.List;

@Data
@Schema(description = "开放接口局部更新企划请求（全部字段可选，至少提供一项，未传字段严格保留原值）")
public class OpenProjectPatchDTO {

    @Size(max = 100, message = "企划名长度不能超过100")
    @Schema(description = "企划名（提供时不可为空白字符串）")
    private String title;

    @Size(max = 100, message = "别名长度不能超过100")
    @Schema(description = "别名（提供时不可为空白字符串）")
    private String alias;

    @Schema(description = "企划简介（传 \"\" 清空简介，省略或 null 保留原简介）")
    private String description;

    @Valid
    @Schema(description = "企划标签数组（传 [] 清空标签，省略或 null 保留原标签）")
    private List<OpenProjectTagDTO> tags;

    @Valid
    @Schema(description = "企划自定义字段数组（传 [] 清空自定义字段，省略或 null 保留原自定义字段；合并后统一校验目标类型必填字段）")
    private List<OpenProjectCustomFieldDTO> customFields;

    @Positive(message = "企划类型ID必须为正整数")
    @Schema(type = "string", description = "企划类型ID（省略或 null 保留原类型）")
    private Long typeId;

    @Schema(description = "目标状态：IN_PROGRESS / COMPLETED（禁止 ARCHIVED，省略或 null 保留原状态）")
    private ProjectStatus status;

    @Positive(message = "封面文件ID必须为正整数")
    @Schema(type = "string", description = "新封面文件ID（bizType=cover，省略或 null 保留原封面）")
    private Long coverFileId;

    @Positive(message = "缩略图文件ID必须为正整数")
    @Schema(type = "string", description = "新缩略图文件ID（bizType=thumbnail，省略或 null 保留原缩略图）")
    private Long thumbnailFileId;

    public boolean hasNoField() {
        return title == null
                && alias == null
                && description == null
                && tags == null
                && customFields == null
                && typeId == null
                && status == null
                && coverFileId == null
                && thumbnailFileId == null;
    }
}
