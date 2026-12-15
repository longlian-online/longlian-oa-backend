package online.longlian.app.pojo.dto.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import online.longlian.app.pojo.dto.common.PageRequestDTO;

@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "平台管理端用户安全列表查询请求参数")
public class AdminUserListDTO extends PageRequestDTO {

    @Schema(description = "关键词（匹配用户名、昵称或邮箱）")
    private String keyword;
}
