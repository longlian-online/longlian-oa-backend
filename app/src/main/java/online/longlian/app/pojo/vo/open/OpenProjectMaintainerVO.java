package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口企划维护者条目")
public class OpenProjectMaintainerVO {

    @JsonLongIdString
    @Schema(type = "string", description = "维护者用户ID")
    private Long userId;

    @Schema(description = "维护者昵称")
    private String nickname;

    @Schema(description = "任命时间")
    private LocalDateTime createdAt;
}
