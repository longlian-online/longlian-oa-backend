package online.longlian.app.usecase.notification;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResolveParamsBO;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 通知来源解析入口，委托 {@link CollaborationNotificationRegistry} 按注册 Spec 批量解析。
 */
@Component
@RequiredArgsConstructor
public class NotificationSourceResolver {

    private final CollaborationNotificationRegistry registry;

    public Map<Long, NotificationResolvedSourceBO> resolve(NotificationSourceResolveParamsBO params) {
        return registry.resolve(params.getOrgId(), params.getSources());
    }
}
