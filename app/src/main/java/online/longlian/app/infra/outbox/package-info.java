/**
 * 事务外异步投递引擎基础设施：同事务入队、重试退避与多处理器分发。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link OutboxService} - 事务内写入待投递消息</li>
 *   <li>{@link OutboxDispatcher} - 定时扫描并分发到期 Outbox 消息</li>
 *   <li>{@link OutboxHandler} - 业务侧消费回调扩展接口</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.infra.outbox;
