/**
 * 认证令牌与 OpenAPI 密钥核心领域：黑名单、刷新会话存储与密钥校验管理。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link TokenBlacklistService} - JWT 黑名单登记与校验</li>
 *   <li>{@link RefreshSessionStore} - 刷新令牌轮换与重放检测存储</li>
 *   <li>{@link TokenRevocationStore} - 按用户维度的令牌全局吊销快照</li>
 *   <li>{@link OpenApiKeyService} - OpenAPI 密钥生成、校验与吊销</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.service.auth;
