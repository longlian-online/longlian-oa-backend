package online.longlian.app.pojo.dto.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "更新当前用户在当前组织的档案信息请求参数")
public class UpdateMyOrgProfileDTO {

    @Schema(description = "组织内 Staff 署名（trim 后最多 50 个字符，null 或空白表示清空）")
    private String staffName;
}
