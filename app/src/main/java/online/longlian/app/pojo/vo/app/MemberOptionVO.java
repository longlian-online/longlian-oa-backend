package online.longlian.app.pojo.vo.app;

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
@Schema(description = "当前组织可选组员")
public class MemberOptionVO {

    @JsonLongIdString
    @Schema(type = "string", description = "组员用户ID")
    private Long userId;

    @Schema(description = "组员昵称")
    private String nickname;

    @Schema(description = "是否已加入指定企划（仅传 projectId 时返回）")
    private Boolean projectMember;
}
