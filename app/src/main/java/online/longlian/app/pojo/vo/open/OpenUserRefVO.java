package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口用户摘要")
public class OpenUserRefVO {

    @JsonLongIdString
    @Schema(type = "string", description = "用户ID")
    private Long userId;

    @Schema(description = "用户昵称")
    private String nickname;
}
