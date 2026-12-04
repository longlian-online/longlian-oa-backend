package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "当前用户在当前组织的成员档案")
public class MyOrgProfileVO {

    @JsonLongIdString
    @Schema(type = "string", description = "成员ID")
    private Long memberId;

    @JsonLongIdString
    @Schema(type = "string", description = "组织ID")
    private Long orgId;

    @Schema(description = "组织内角色：ORG_OWNER/ORG_ADMIN/ORG_USER")
    private String orgRole;

    @Schema(description = "组织内 Staff 署名（为空时名单回退系统昵称）")
    private String staffName;

    @Schema(description = "入组时间")
    private LocalDateTime joinedAt;
}
