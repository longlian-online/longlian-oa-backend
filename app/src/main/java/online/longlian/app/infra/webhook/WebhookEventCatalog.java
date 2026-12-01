package online.longlian.app.infra.webhook;

import java.util.Set;

/**
 * 组织级 Webhook 支持的事件类型目录。
 */
public final class WebhookEventCatalog {

    public static final String WILDCARD = "*";
    public static final String PING = "webhook.ping";

    public static final String TASK_CLAIMED = "task.claimed";
    public static final String TASK_UNLOCKED = "task.unlocked";
    public static final String TASK_SUBMITTED = "task.submitted";
    public static final String TASK_REJECTED = "task.rejected";
    public static final String TASK_ABANDONED = "task.abandoned";

    public static final String PROJECT_CREATED = "project.created";
    public static final String ITEM_CREATED = "item.created";
    public static final String ITEM_COMPLETED = "item.completed";

    public static final String MEMBER_JOIN_APPLIED = "member.join_applied";
    public static final String DELETION_REQUESTED = "deletion.requested";

    public static final Set<String> SUBSCRIBABLE_EVENTS = Set.of(
            WILDCARD,
            TASK_CLAIMED,
            TASK_UNLOCKED,
            TASK_SUBMITTED,
            TASK_REJECTED,
            TASK_ABANDONED,
            PROJECT_CREATED,
            ITEM_CREATED,
            ITEM_COMPLETED,
            MEMBER_JOIN_APPLIED,
            DELETION_REQUESTED
    );

    private WebhookEventCatalog() {
    }

    public static boolean isSubscribable(String eventType) {
        return eventType != null && SUBSCRIBABLE_EVENTS.contains(eventType);
    }
}
