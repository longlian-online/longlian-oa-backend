package online.longlian.app.usecase.notification;

/**
 * 协作通知邮件投递合封策略。
 * <p>
 * 站内信（{@code user_notification}）始终按收件人逐条独立写入，保证个人未读/已读状态隔离；
 * 异步邮件在写入 Outbox 阶段根据各 {@link CollaborationNotificationSpec#emailGroupingPolicy()} 声明自动分流：
 * <ul>
 *   <li>{@link #INDIVIDUAL}：逐人独立单发（默认），每人生成 1 条 {@code INBOX_EMAIL}，链接带个人 {@code notificationId}；</li>
 *   <li>{@link #SHARED_TO}：同事件多人并列放入 {@code To} 群发，收件人互相可见（适用于同权责管理员审核协同）；</li>
 *   <li>{@link #SHARED_BCC}：同事件多人放入 {@code BCC} 密送群发，收件人互相不可见（适用于大范围广播通知）。</li>
 * </ul>
 */
public enum EmailGroupingPolicy {
    INDIVIDUAL,
    SHARED_TO,
    SHARED_BCC
}
