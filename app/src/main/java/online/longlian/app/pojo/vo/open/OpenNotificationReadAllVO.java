package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口全部通知已读响应")
public class OpenNotificationReadAllVO {

    @Schema(description = "标记已读时间")
    private LocalDateTime readAt;
}
