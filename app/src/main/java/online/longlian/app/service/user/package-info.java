/**
 * 用户领域：个人资料/偏好、密码邮箱安全、邀请注册入组及跨模块复用的用户摘要/头像解析。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link UserService} - 用户资料、安全与邀请注册门面入口</li>
 *   <li>{@link UserSummaryResolver} - 批量解析用户摘要与 64x64 头像链接</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.service.user;
