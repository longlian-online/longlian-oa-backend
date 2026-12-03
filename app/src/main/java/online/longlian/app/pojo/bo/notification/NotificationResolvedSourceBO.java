package online.longlian.app.pojo.bo.notification;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationResolvedSourceBO {
    private NotificationSourceResultBO source;
    private List<Long> imageResourceIds;
    private String label;
    private String message;
    private String targetPath;
    private String avatarFallback;

    public NotificationResolvedSourceBO(NotificationSourceResultBO source, List<Long> imageResourceIds) {
        this(source, imageResourceIds, null, null, null, null);
    }
}
