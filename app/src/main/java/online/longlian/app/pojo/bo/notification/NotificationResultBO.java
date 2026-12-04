package online.longlian.app.pojo.bo.notification;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;
import online.longlian.common.enumeration.InboxNotificationKind;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationResultBO {
    private Long id;
    private InboxNotificationKind kind;
    private Long sourceId;
    private LocalDateTime createdAt;
    private LocalDateTime readAt;
    private NotificationSourceResultBO source;
    private String thumbnailUrl;
    private String label;
    private String message;
    private String targetPath;
    private String avatarFallback;

    public NotificationResultBO(Long id, InboxNotificationKind kind, Long sourceId, LocalDateTime createdAt,
                                LocalDateTime readAt, NotificationSourceResultBO source, String thumbnailUrl) {
        this(id, kind, sourceId, createdAt, readAt, source, thumbnailUrl, null, null, null, null);
    }
}
