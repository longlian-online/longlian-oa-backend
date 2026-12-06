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
public class NotificationBatchCreateParamsBO {
    private Long orgId;
    private Long actorUserId;
    private List<NotificationCreateBO> notifications;
}
