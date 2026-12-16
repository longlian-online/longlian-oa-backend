package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Positive;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

@Data
@Schema(description = "开放接口通知列表游标参数")
public class OpenNotificationListDTO {

    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Schema(type = "string", example = "2026-10-22 12:00:00", description = "游标：上一页最后一条通知的创建时间（三个游标参数须同时提供或同时省略）")
    private LocalDateTime beforeCreatedAt;

    @Positive(message = "游标通知ID必须为正整数")
    @Schema(type = "string", description = "游标：上一页最后一条通知ID")
    private Long beforeId;

    @Schema(description = "游标：上一页最后一条通知在拉取时是否未读（readAt == null 为 true）")
    private Boolean beforeUnread;

    @AssertTrue(message = "通知游标参数必须同时提供")
    @Schema(hidden = true)
    public boolean isCursorPaired() {
        return (beforeCreatedAt == null) == (beforeId == null) && (beforeId == null) == (beforeUnread == null);
    }
}
