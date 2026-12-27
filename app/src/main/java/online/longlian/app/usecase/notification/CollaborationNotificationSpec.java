package online.longlian.app.usecase.notification;

import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.common.enumeration.InboxNotificationKind;

import java.util.List;
import java.util.Map;

/**
 * 协作通知类型扩展点：集中定义单个协作通知类型的展示元信息、邮件群发策略、文案生成、站内跳转路径与来源批量解析逻辑。
 */
public interface CollaborationNotificationSpec {

    InboxNotificationKind kind();

    String label();

    String preferenceHint();

    Map<Long, NotificationResolvedSourceBO> resolve(Long orgId, List<Long> sourceIds);

    /**
     * 声明该协作通知类型的邮件合封投递策略，默认逐人独立单发（{@link EmailGroupingPolicy#INDIVIDUAL}）。
     */
    default EmailGroupingPolicy emailGroupingPolicy() {
        return EmailGroupingPolicy.INDIVIDUAL;
    }
}
