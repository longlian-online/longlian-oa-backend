/**
 * 站内通知与邮件投递编排用例：通知查询/已读、跨表来源解析、审核通知发布及 Outbox 邮件发送。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link InboxNotificationService} - 站内通知查询、创建与已读状态管理</li>
 *   <li>{@link AdminReviewNotificationPublisher} - 入组/删除审核通知发布入口</li>
 *   <li>{@link InboxEmailOutboxHandler} - 站内通知邮件 Outbox 消费处理器</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.usecase.notification;
