package online.longlian.app.pojo.dto.app;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.InboxNotificationKind;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "按通知类型与来源标记已读请求")
public class NotificationReadBySourceDTO {

    @NotNull(message = "通知类型不能为空")
    @Schema(description = "协作通知类型", example = "DELETION_REQUEST", requiredMode = Schema.RequiredMode.REQUIRED)
    private InboxNotificationKind kind;

    @NotNull(message = "来源ID不能为空")
    @Positive(message = "来源ID必须为正整数")
    @Schema(description = "通知关联的业务来源ID", example = "56", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long sourceId;
}
