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
@Schema(description = "开放接口单条通知已读响应")
public class OpenNotificationReadVO {

    @JsonLongIdString
    @Schema(type = "string", description = "通知ID")
    private Long id;

    @Schema(description = "已读时间")
    private LocalDateTime readAt;
}
