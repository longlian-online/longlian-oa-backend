package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "组织角色简要信息")
public class OrgRoleBriefVO {

    @JsonLongIdString
    @Schema(type = "string", description = "角色ID")
    private Long id;

    @Schema(description = "角色名称")
    private String name;
}
