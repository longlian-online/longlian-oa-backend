/**
 * 邮件发送基础设施：策略路由与 HTML 模板渲染发送。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link NotificationManager} - 邮件发送统一调度入口</li>
 *   <li>{@link NotificationService} - 通知发送策略接口（Email / Null）</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.infra.mail;
