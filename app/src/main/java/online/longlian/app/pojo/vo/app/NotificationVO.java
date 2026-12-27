package online.longlian.app.pojo.vo.app;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
@Schema(description = "站内通知")
public class NotificationVO {

    @JsonLongIdString
    @Schema(type = "string", description = "通知ID")
    private Long id;

    @Schema(description = "通知类型",
            allowableValues = {"TASK_READY", "ITEM_COMPLETED", "TASK_ASSIGNED", "JOIN_APPLICATION",
                    "DELETION_REQUEST", "TASK_REJECTED", "PROJECT_LEADER_TRANSFERRED", "TASK_COMPLETED",
                    "PROJECT_MAINTAINER_GRANTED", "PROJECT_MAINTAINER_REVOKED"})
    private String kind;

    @JsonLongIdString
    @Schema(type = "string", description = "来源对象ID")
    private Long sourceId;

    @Schema(type = "string", example = "2026-10-22 12:00:00", description = "创建时间")
    private LocalDateTime createdAt;

    @Schema(type = "string", example = "2026-10-22 12:00:00", nullable = true, description = "已读时间，未读时为 null")
    private LocalDateTime readAt;

    /**
     * @deprecated 仅用于旧版前端过渡兼容，请改用 {@link #label}、{@link #message}、{@link #targetPath}、{@link #avatarFallback}，
     * 前端全量切换后移除。
     */
    @Deprecated(forRemoval = true)
    @Schema(nullable = true, deprecated = true,
            description = "已废弃，仅用于旧版前端过渡兼容，请改用 label / message / targetPath / avatarFallback；来源不可访问时为 null")
    private NotificationSourceVO source;

    @Schema(nullable = true, description = "当前页已授权图片读取链接，无可读图片时为 null")
    private String thumbnailUrl;

    @Schema(description = "协作通知类型中文标签")
    private String label;

    @Schema(description = "服务端统一渲染的通知正文")
    private String message;

    @Schema(nullable = true, description = "站内跳转相对路径；来源不可访问时为 null")
    private String targetPath;

    @Schema(nullable = true, description = "无缩略图时的头像兜底文字")
    private String avatarFallback;
}
