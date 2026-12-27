/**
 * 邮件发送基础设施：通用多收件人 SMTP 投递、按需热连接复用池与验证码通知策略路由。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link SmtpMailClient} - 通用邮件投递客户端（支持 To/CC/BCC、自动分片、坏地址剔除重发与热连接复用）</li>
 *   <li>{@link MailMessage} - 不可变邮件投递模型</li>
 *   <li>{@link InvalidMailRecipientException} - 收件人地址全部无效异常</li>
 *   <li>{@link MailDeliveryException} - 脱敏后的邮件传输异常</li>
 *   <li>{@link NotificationManager} - 验证码通知统一调度入口</li>
 *   <li>{@link NotificationService} - 验证码通知发送策略接口（Email / Null）</li>
 * </ul>
 * 包内其余非 {@code public} 类型（如 {@code SmtpSessionPool}）为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.infra.mail;
