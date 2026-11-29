/**
 * 平台级写请求幂等基础设施。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link OpenWriteCommandService} - OpenAPI 写请求幂等执行包装入口</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.infra.idempotency;
